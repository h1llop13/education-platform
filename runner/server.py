"""Loopback-only prototype. Every case gets a fresh, disposable container."""
from http.server import BaseHTTPRequestHandler, ThreadingHTTPServer
import hmac
import json
import os
import re
import subprocess
import threading
import uuid

IMAGES = {
    'JAVA': 'eclipse-temurin:21-jdk-jammy',
    'PYTHON': 'python:3.13-slim',
    'JAVASCRIPT': 'node:22-bookworm-slim',
}
# The shell receives only fixed commands. Source travels on stdin. All files are in tmpfs.
COMMANDS = {
    'JAVA': '''cat > Main.java
timeout -k 1 6 javac -J-Xmx96m -J-XX:ActiveProcessorCount=1 -proc:none Main.java 2>err
rc=$?
if [ "$rc" = 1 ]; then head -c 1200 err; exit 10; fi
if [ "$rc" != 0 ]; then exit "$rc"; fi
exec timeout -k 1 3 java -XX:ActiveProcessorCount=1 -Xmx96m -XX:+ExitOnOutOfMemoryError Main''',
    'PYTHON': 'cat > main.py; exec timeout -k 1 3 python3 -IB main.py',
    'JAVASCRIPT': 'cat > main.js; exec timeout -k 1 3 node --max-old-space-size=96 main.js',
}
LIMIT = threading.BoundedSemaphore(2)


def program(language, source, a, b, trial=False):
    # Trials reserve stdout for the learner's prints. Only the wrapper's tagged
    # return value goes to stderr. Graded runs keep the strict integer protocol.
    if language == 'JAVA':
        output = 'System.err.print("\\nEDU_RETURN=" + result);' if trial else 'System.out.print(result);'
        return ('class Solution {\n' + source + '\n}\n'
                'public class Main { public static void main(String[] args) {\n'
                f'    int result = Solution.solve({a}, {b});\n'
                '    ' + output + '\n}}\n')
    if language == 'PYTHON':
        output = 'import sys\nprint("\\nEDU_RETURN=" + str(result), file=sys.stderr)' if trial else 'print(result)'
        return source + f'\nresult = solve({a}, {b})\nassert type(result) is int\n' + output + '\n'
    output = 'process.stderr.write("\\nEDU_RETURN=" + value);' if trial else 'console.log(value);'
    return ('"use strict";\n' + source + f'\nconst value = solve({a}, {b});\n'
            'if (!Number.isInteger(value)) throw Error("Expected integer");\n' + output + '\n')


def run_case(language, source, a, b, trial=False):
    name = 'edu-case-' + uuid.uuid4().hex
    cmd = [
        'docker', 'run', '--name', name, '--rm', '--pull=never', '-i',
        '--network=none', '--read-only', '--cap-drop=ALL', '--security-opt=no-new-privileges',
        '--user=65534:65534', '--cpus=1', '--memory=384m', '--memory-swap=384m',
        '--pids-limit=64', '--ulimit', 'nofile=128:128', '--ulimit', 'fsize=1048576:1048576',
        '--tmpfs', '/tmp:rw,noexec,nosuid,nodev,size=24m,mode=1777',
        '--workdir=/tmp', '--log-driver=none', '--env=HOME=/tmp',
        '--entrypoint=/bin/sh', IMAGES[language], '-c',
        # Bound user output inside the container before it reaches the worker.
        'umask 077\n(\n' + COMMANDS[language] + '\n) >out 2>errors\n'
        'rc=$?\nhead -c 2048 out\nhead -c 1024 errors >&2\nexit "$rc"',
    ]
    try:
        job = subprocess.run(cmd, input=program(language, source, a, b, trial).encode(),
                             capture_output=True, timeout=14)
    except subprocess.TimeoutExpired:
        subprocess.run(['docker', 'rm', '-f', name], capture_output=True, timeout=5)
        return {'status': 'TIME_LIMIT'}
    return read_result(language, job, trial)


def read_result(language, job, trial):
    rc = job.returncode
    if rc in (125, 126, 127):
        raise RuntimeError('Container unavailable')
    if rc in (124, 137):
        return {'status': 'LIMIT'}
    if rc == 10 and language == 'JAVA':
        return {'status': 'COMPILATION_ERROR', 'detail': job.stdout.decode(errors='replace')[:800]}
    extra = {}
    if trial:
        extra['console'] = job.stdout[:2000].decode(errors='replace')
        if len(job.stdout) > 2000:
            extra['console'] += '\n… Вывод сокращён'
    if rc:
        return {'status': 'RUNTIME_ERROR', 'detail': job.stderr.decode(errors='replace')[:600], **extra}
    if trial:
        _, marker, value = job.stderr.rpartition(b'\nEDU_RETURN=')
        raw = value.strip() if marker else b''
    else:
        raw = job.stdout.strip() if len(job.stdout) < 2048 else b''
    if not re.fullmatch(rb'-?[0-9]{1,10}', raw) or not valid_int(int(raw)):
        return {'status': 'INVALID_OUTPUT', **extra}
    return {'status': 'OK', 'value': int(raw), **extra}


def valid_int(value):
    return type(value) is int and -(2**31) <= value < 2**31


def evaluate(data):
    language, source, pairs = data['language'], data['source'], data['inputs']
    trial = data.get('trial', False)
    if (language not in IMAGES or not isinstance(source, str) or not 1 <= len(source) <= 8000
            or not isinstance(pairs, list) or not 1 <= len(pairs) <= 10
            or type(trial) is not bool or (trial and len(pairs) != 1)
            or not all(isinstance(pair, list) and len(pair) == 2 and all(map(valid_int, pair)) for pair in pairs)):
        raise ValueError()
    return [run_case(language, source, a, b, trial) for a, b in pairs]


class Handler(BaseHTTPRequestHandler):
    def setup(self):
        super().setup()
        self.connection.settimeout(8)

    def do_GET(self):
        if self.path != '/health':
            return self.send_error(404)
        self.send_response(204)
        self.end_headers()

    def do_POST(self):
        if self.path != '/run' or not hmac.compare_digest(self.headers.get('X-Runner-Key', ''), self.server.key):
            return self.send_error(403)
        if not LIMIT.acquire(blocking=False):
            return self.send_error(429)
        try:
            size = int(self.headers.get('Content-Length', '0'))
            if not 0 < size <= 65536:
                return self.send_error(400)
            results = evaluate(json.loads(self.rfile.read(size)))
        except (ValueError, KeyError, TypeError):
            return self.send_error(400)
        except (OSError, RuntimeError, subprocess.SubprocessError):
            return self.send_error(503)
        finally:
            LIMIT.release()
        payload = json.dumps(results).encode()
        self.send_response(200)
        self.send_header('Content-Type', 'application/json')
        self.send_header('Content-Length', str(len(payload)))
        self.end_headers()
        self.wfile.write(payload)


if __name__ == '__main__':
    key = os.environ.get('PRACTICE_KEY', '')
    if len(key) < 32 or not key.isascii():
        raise SystemExit('Set PRACTICE_KEY to a random ASCII secret of at least 32 characters.')
    with ThreadingHTTPServer(('127.0.0.1', 8091), Handler) as server:
        server.key = key
        print('Practice runner listening on 127.0.0.1:8091', flush=True)
        server.serve_forever()

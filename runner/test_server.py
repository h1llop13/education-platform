import errno
import os
from pathlib import Path
import tempfile
import subprocess
import unittest
from unittest.mock import patch
from isolation_probe import check_network
from server import program, run_case, evaluate, read_result

SOLUTIONS = {
    'JAVA': 'static int solve(int a, int b) { return a + b; }',
    'PYTHON': 'def solve(a, b):\n    return a + b',
    'JAVASCRIPT': 'function solve(a, b) { return a + b; }',
}
TRIALS = {
    'JAVA': 'static int solve(int a,int b) { System.out.println("test"); return a * b + 100; }',
    'PYTHON': 'def solve(a, b):\n    print("test")\n    return a * b + 100',
    'JAVASCRIPT': 'function solve(a, b) { console.log("test"); return a * b + 100; }',
}


class Wrappers(unittest.TestCase):
    def run_fixture(self, work, language, source):
        # Fixed test fixtures only. Submissions always go through Docker.
        if language == 'JAVA':
            Path(work, 'Main.java').write_text(source)
            subprocess.run(['javac', '--release', '21', '-proc:none', 'Main.java'], cwd=work, check=True)
            cmd = ['java', 'Main']
        else:
            cmd = ['python3', '-IB', '-c', source] if language == 'PYTHON' else ['node', '-e', source]
        return subprocess.run(cmd, cwd=work, capture_output=True, timeout=8, check=True)

    def test_trial_separates_console_and_return_in_every_language(self):
        with tempfile.TemporaryDirectory() as work:
            for language, sample in TRIALS.items():
                with self.subTest(language=language):
                    source = program(language, sample, 2, 3, trial=True)
                    job = self.run_fixture(work, language, source)
                    self.assertEqual(read_result(language, job, True),
                                     {'status': 'OK', 'value': 106, 'console': 'test\n'}, job.stderr)

    def test_trial_requires_one_pair_and_an_integer_return(self):
        for flag, pairs in [('false', [[1, 2]]), (True, [[1, 2], [3, 4]])]:
            with self.assertRaises(ValueError):
                evaluate({'source': 'sample', 'language': 'JAVA', 'inputs': pairs, 'trial': flag})
        job = subprocess.CompletedProcess([], 0, stdout=b'42', stderr=b'')
        self.assertEqual(read_result('JAVA', job, True)['status'], 'INVALID_OUTPUT')
        job = subprocess.CompletedProcess([], 0, stdout=b'x' * 2048, stderr=b'\nEDU_RETURN=0')
        result = read_result('JAVA', job, True)
        self.assertEqual(result['value'], 0)
        self.assertTrue(result['console'].endswith('Вывод сокращён'))
        self.assertEqual(read_result('JAVA', job, False), {'status': 'INVALID_OUTPUT'})

    def test_trusted_fixtures(self):
        # Only these fixed, developer-authored samples. No submission path uses local interpreters.
        with tempfile.TemporaryDirectory() as work:
            for language, sample in SOLUTIONS.items():
                with self.subTest(language=language):
                    source = program(language, sample, -8, 3)
                    self.assertEqual(self.run_fixture(work, language, source).stdout.strip(), b'-5')

    def test_bad_arguments(self):
        for inputs in [[], [[0, True]], [[2**31, 0]], [['a', 1]], [[0, 0]] * 11]:
            with self.assertRaises(ValueError):
                evaluate({'source': 'sample', 'language': 'JAVA', 'inputs': inputs})

    @patch('server.subprocess.run')
    def test_output_must_be_one_integer(self, execute):
        for output in (b'ACCEPTED', b'4\n5', b'2147483648', b''):
            execute.return_value = subprocess.CompletedProcess([], 0, stdout=output)
            self.assertEqual(run_case('JAVA', 'sample', 2, 2)['status'], 'INVALID_OUTPUT')
        execute.return_value = subprocess.CompletedProcess([], 125)
        with self.assertRaises(RuntimeError):
            run_case('JAVA', 'sample', 2, 2)

    @patch('server.subprocess.run')
    def test_compiler_errors_and_limits(self, execute):
        execute.return_value = subprocess.CompletedProcess([], 10, stdout=b'invalid method')
        self.assertEqual(run_case('JAVA', 'sample', 0, 0)['status'], 'COMPILATION_ERROR')
        execute.return_value = subprocess.CompletedProcess([], 124)
        self.assertEqual(run_case('JAVA', 'sample', 0, 0)['status'], 'LIMIT')


class NetworkProbe(unittest.TestCase):
    def run_probe(self, flags, outcomes):
        with patch('socket.if_nameindex', return_value=[(1, 'lo'), (2, 'extra0')]), \
                patch.object(Path, 'read_text', side_effect=['0x9', flags]), \
                patch('socket.socket') as factory:
            connect = factory.return_value.__enter__.return_value.connect
            connect.side_effect = outcomes
            check_network()
            self.assertEqual(connect.call_count, 2)

    def test_down_device_without_routes(self):
        for error in (errno.ENETUNREACH, errno.EAFNOSUPPORT):
            self.run_probe('0x80', [OSError(errno.ENETUNREACH, ''), OSError(error, '')])

    def test_active_device_is_rejected(self):
        with self.assertRaisesRegex(AssertionError, 'extra0'):
            self.run_probe('0x81', [])

    def test_route_is_rejected_for_each_family(self):
        with self.assertRaisesRegex(AssertionError, '192.0.2.1'):
            self.run_probe('0x80', [None])
        with self.assertRaisesRegex(AssertionError, '2001:db8::1'):
            self.run_probe('0x80', [OSError(errno.ENETUNREACH, ''), None])

    def test_unexpected_error_is_not_treated_as_isolation(self):
        with self.assertRaises(OSError):
            self.run_probe('0x80', [OSError(errno.EMFILE, '')])


@unittest.skipUnless(os.environ.get('TEST_PRACTICE_DOCKER') == '1', 'requires local Docker images')
class Containers(unittest.TestCase):
    def test_trial_console(self):
        for language, sample in TRIALS.items():
            with self.subTest(language=language):
                self.assertEqual(run_case(language, sample, 2, 3, trial=True),
                                 {'status': 'OK', 'value': 106, 'console': 'test\n'})

    def test_all_languages(self):
        for language, sample in SOLUTIONS.items():
            with self.subTest(language=language):
                self.assertEqual(run_case(language, sample, -8, 3), {'status': 'OK', 'value': -5})

    def test_limit_and_invalid_java(self):
        self.assertEqual(run_case('JAVA', 'static int solve(int a,int b){while(true){}}', 1, 2)['status'], 'LIMIT')
        self.assertEqual(run_case('JAVA', 'broken method', 1, 2)['status'], 'COMPILATION_ERROR')

    def test_isolation(self):
        sample = Path(__file__).with_name('isolation_probe.py').read_text()
        result = run_case('PYTHON', sample, 1, 2)
        self.assertEqual(result, {'status': 'OK', 'value': 3}, result.get('detail'))


if __name__ == '__main__':
    unittest.main()

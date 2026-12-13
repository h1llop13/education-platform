#!/usr/bin/env python3
"""Backup the local Compose database and uploads, or test recovery in a temporary database."""
import argparse
import hashlib
import json
import os
from pathlib import Path, PurePosixPath
import shutil
import subprocess
import tarfile
import tempfile
import uuid
from datetime import datetime, timezone

ROOT = Path(__file__).resolve().parents[1]


def docker(*args, **kwargs):
    return subprocess.run(['docker', 'compose', 'exec', '-T', 'postgres', *args], cwd=ROOT, check=True, **kwargs)


def digest(path):
    hasher = hashlib.sha256()
    with path.open('rb') as stream:
        for chunk in iter(lambda: stream.read(1024 * 1024), b''):
            hasher.update(chunk)
    return hasher.hexdigest()


def make_backup(output, uploads):
    output = output.resolve()
    output.mkdir(parents=True, exist_ok=True)
    with tempfile.TemporaryDirectory(prefix='education-backup-') as temporary:
        stage = Path(temporary)
        with (stage / 'database.dump').open('wb') as stream:
            docker('sh', '-c', 'exec pg_dump --username="$POSTGRES_USER" --dbname="$POSTGRES_DB" --format=custom', stdout=stream)
        if not (stage / 'database.dump').stat().st_size:
            raise ValueError('Database dump is empty')
        destination = stage / 'uploads'
        destination.mkdir()
        if uploads.exists():
            if uploads.is_symlink() or any(item.is_symlink() for item in uploads.rglob('*')):
                raise ValueError('Uploads must not contain symbolic links')
            shutil.copytree(uploads, destination, dirs_exist_ok=True)
        checksums = {item.relative_to(stage).as_posix(): digest(item) for item in stage.rglob('*') if item.is_file()}
        (stage / 'manifest.json').write_text(json.dumps({'version': 1, 'createdAt': datetime.now(timezone.utc).isoformat(), 'sha256': checksums}, indent=2))
        archive = output / ('education-' + datetime.now(timezone.utc).strftime('%Y%m%dT%H%M%SZ') + '-' + uuid.uuid4().hex[:8] + '.tar.gz')
        partial = archive.with_suffix(archive.suffix + '.partial')
        try:
            with tarfile.open(partial, 'w:gz') as tar:
                for name in ('manifest.json', 'database.dump', 'uploads'):
                    tar.add(stage / name, arcname=name)
            with tempfile.TemporaryDirectory(prefix='education-verify-') as check:
                unpack_verified(partial, Path(check))
            partial.rename(archive)
        finally:
            partial.unlink(missing_ok=True)
        print(archive)


def unpack_verified(archive, target):
    with tarfile.open(archive, 'r:gz') as tar:
        names = set()
        for member in tar.getmembers():
            name = PurePosixPath(member.name)
            if (name.is_absolute() or '..' in name.parts or member.name in names
                    or not (member.isfile() or member.isdir())
                    or not (member.name in ('manifest.json', 'database.dump', 'uploads') or member.name.startswith('uploads/'))):
                raise ValueError('Unsafe or unexpected archive entry: ' + member.name)
            names.add(member.name)
            path = target / member.name
            if member.isdir():
                path.mkdir(parents=True, exist_ok=True)
            else:
                path.parent.mkdir(parents=True, exist_ok=True)
                with tar.extractfile(member) as source, path.open('wb') as output:
                    shutil.copyfileobj(source, output)
    manifest = json.loads((target / 'manifest.json').read_text())
    if manifest.get('version') != 1 or not isinstance(manifest.get('sha256'), dict):
        raise ValueError('Unsupported backup manifest')
    actual = {item.relative_to(target).as_posix(): digest(item) for item in target.rglob('*') if item.is_file() and item.relative_to(target).as_posix() != 'manifest.json'}
    if manifest['sha256'] != actual or not (target / 'database.dump').stat().st_size:
        raise ValueError('Backup checksums do not match or database dump is empty')
    return manifest


def restore_check(archive):
    # Never restore over the working database. A unique database is created and removed here.
    database = 'education_restore_' + uuid.uuid4().hex
    created = False
    with tempfile.TemporaryDirectory(prefix='education-restore-') as temporary:
        stage = Path(temporary)
        unpack_verified(archive, stage)
        try:
            docker('sh', '-c', 'exec createdb --username="$POSTGRES_USER" "$1"', 'sh', database)
            created = True
            with (stage / 'database.dump').open('rb') as stream:
                docker('sh', '-c', 'exec pg_restore --username="$POSTGRES_USER" --dbname="$1" --exit-on-error --no-owner --no-acl', 'sh', database, stdin=stream)
            result = docker('sh', '-c', 'exec psql --username="$POSTGRES_USER" --dbname="$1" -At -c "SELECT stored_filename FROM stored_files"', 'sh', database, capture_output=True, text=True)
            for filename in result.stdout.splitlines():
                path = stage / 'uploads' / filename
                if Path(filename).name != filename or not path.is_file():
                    raise ValueError('Missing uploaded file: ' + filename)
            print('Database restored successfully; all registered uploaded files are present.')
        finally:
            if created:
                docker('sh', '-c', 'exec dropdb --username="$POSTGRES_USER" "$1"', 'sh', database)


def main():
    parser = argparse.ArgumentParser(description=__doc__)
    sub = parser.add_subparsers(dest='command', required=True)
    backup = sub.add_parser('backup')
    backup.add_argument('--output', type=Path, default=ROOT / 'backups')
    backup.add_argument('--uploads', type=Path, default=Path(os.environ.get('UPLOAD_DIR', str(ROOT / 'uploads'))))
    for name in ('verify', 'restore-check'):
        sub.add_parser(name).add_argument('archive', type=Path)
    args = parser.parse_args()
    if args.command == 'backup':
        make_backup(args.output, args.uploads)
    elif args.command == 'verify':
        with tempfile.TemporaryDirectory(prefix='education-verify-') as temporary:
            unpack_verified(args.archive, Path(temporary))
        print('Archive structure and checksums are valid.')
    else:
        restore_check(args.archive)


if __name__ == '__main__':
    main()

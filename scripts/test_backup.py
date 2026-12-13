import hashlib
import io
import json
from pathlib import Path
import tarfile
import tempfile
import unittest
from backup import unpack_verified


class BackupVerificationTest(unittest.TestCase):
    def archive(self, root, entries):
        path = root / 'backup.tar.gz'
        with tarfile.open(path, 'w:gz') as tar:
            for name, value in entries.items():
                entry = tarfile.TarInfo(name)
                entry.size = len(value)
                tar.addfile(entry, io.BytesIO(value))
        return path

    def entries(self):
        files = {'database.dump': b'pg-dump-test-fixture', 'uploads/image.png': b'image'}
        return {**files, 'manifest.json': json.dumps({'version': 1, 'sha256': {name: hashlib.sha256(value).hexdigest() for name, value in files.items()}}).encode()}

    def test_roundtrip(self):
        with tempfile.TemporaryDirectory() as temporary:
            root = Path(temporary)
            target = root / 'restored'
            unpack_verified(self.archive(root, self.entries()), target)
            self.assertEqual((target / 'uploads/image.png').read_bytes(), b'image')

    def test_rejects_modified_file(self):
        with tempfile.TemporaryDirectory() as temporary:
            root = Path(temporary)
            entries = self.entries()
            entries['database.dump'] = b'changed'
            with self.assertRaises(ValueError):
                unpack_verified(self.archive(root, entries), root / 'restored')

    def test_rejects_path_traversal(self):
        with tempfile.TemporaryDirectory() as temporary:
            root = Path(temporary)
            with self.assertRaises(ValueError):
                unpack_verified(self.archive(root, {'../outside': b'bad'}), root / 'restored')
            self.assertFalse((root / 'outside').exists())

    def test_rejects_symbolic_links(self):
        with tempfile.TemporaryDirectory() as temporary:
            root = Path(temporary)
            path = root / 'backup.tar.gz'
            with tarfile.open(path, 'w:gz') as tar:
                link = tarfile.TarInfo('uploads/link')
                link.type = tarfile.SYMTYPE
                link.linkname = '/etc/passwd'
                tar.addfile(link)
            with self.assertRaises(ValueError):
                unpack_verified(path, root / 'restored')


if __name__ == '__main__':
    unittest.main()

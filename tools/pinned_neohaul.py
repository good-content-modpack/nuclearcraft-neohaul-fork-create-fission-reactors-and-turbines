"""Only read catalogue inputs from the pinned Git tree, never the checkout's mutable files."""
from pathlib import Path
import subprocess


class PinnedTree:
    def __init__(self, checkout: Path, revision: str):
        self.checkout = checkout
        self.revision = revision
        if self._git('rev-parse', '--verify', 'HEAD').strip() != revision:
            raise ValueError('Neohaul checkout HEAD is not the pinned revision')

    def _git(self, *arguments):
        return subprocess.check_output(['git', '-C', self.checkout, *arguments], text=True, encoding='utf-8')

    def read(self, path: str):
        return self._git('show', f'{self.revision}:{path}')

    def json_files(self, directory: str):
        entries = self._git('ls-tree', '-r', '-z', '--name-only', self.revision, '--', directory)
        prefix = directory.rstrip('/') + '/'
        return sorted(name for name in entries.split('\0') if name.startswith(prefix)
                      and name.endswith('.json') and '/' not in name[len(prefix):])

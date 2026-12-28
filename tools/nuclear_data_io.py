"""Pure helpers for generated nuclear resources and recovery validation."""
from collections import Counter
from pathlib import Path
import shutil


def recovery_quantities(results, namespace):
    return Counter((row['item'].removeprefix(namespace), row.get('count', 1), row.get('chance', 1.0)) for row in results)


def publish_generated(staged: Path, destination: Path):
    """Install a complete tree and retain the last success if the final rename fails."""
    if staged.is_symlink() or not staged.is_dir():
        raise ValueError(f'Expected generated directory: {staged}')
    backup = destination.with_name(destination.name + '.previous')
    for path in (destination, backup):
        if path.is_symlink() or (path.exists() and not path.is_dir()):
            raise ValueError(f'Expected generated directory: {path}')
    if backup.exists():
        if destination.exists():
            raise ValueError(f'Generated resource backup already exists: {backup}')
        backup.rename(destination)
    replaced = destination.exists()
    if replaced:
        destination.rename(backup)
    try:
        staged.rename(destination)
    except OSError:
        if replaced:
            backup.rename(destination)
        raise
    if replaced:
        shutil.rmtree(backup)

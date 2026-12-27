"""Isolated unit checks for importer inputs and optimization guards; no Git or generators execute."""
from pathlib import Path
import tempfile
from unittest import TestCase, main
from unittest.mock import patch

from pinned_neohaul import PinnedTree

HERE = Path(__file__).resolve().parent


class ImportGuardsTest(TestCase):
    @patch('pinned_neohaul.subprocess.check_output')
    def test_head_mismatch_rejected_before_any_input_read(self, git):
        git.return_value = 'unreviewed\n'
        with self.assertRaisesRegex(ValueError, 'not the pinned revision'):
            PinnedTree(Path('/unused/checkout'), 'pinned')
        git.assert_called_once_with(['git', '-C', Path('/unused/checkout'), 'rev-parse', '--verify', 'HEAD'], text=True, encoding='utf-8')

    @patch('pinned_neohaul.subprocess.check_output')
    def test_every_read_and_path_listing_is_from_the_pinned_tree(self, git):
        git.side_effect = ['pinned\n', 'data/recipes/z.json\0data/recipes/nested/y.json\0data/recipes/a.json\0', 'pinned contents']
        checkout = Path('/unused/checkout')
        tree = PinnedTree(checkout, 'pinned')
        self.assertEqual(['data/recipes/a.json', 'data/recipes/z.json'], tree.json_files('data/recipes'))
        self.assertEqual('pinned contents', tree.read('data/recipes/a.json'))
        self.assertIn(['git', '-C', checkout, 'ls-tree', '-r', '-z', '--name-only', 'pinned', '--', 'data/recipes'],
                      [call.args[0] for call in git.call_args_list])
        self.assertIn(['git', '-C', checkout, 'show', 'pinned:data/recipes/a.json'], [call.args[0] for call in git.call_args_list])

    @patch('pinned_neohaul.subprocess.check_output')
    def test_optimized_entry_points_refuse_to_run_before_any_changes(self, git):
        with tempfile.TemporaryDirectory() as fixture:
            root = Path(fixture)
            previous = root / 'build/generated/nuclear/prior'
            previous.parent.mkdir(parents=True)
            previous.write_text('retained')
            for name in ('import_neohaul.py', 'resources.py', 'check_recipes.py'):
                with self.subTest(name=name):
                    code = compile((HERE / name).read_text(), name, 'exec', optimize=1)
                    with self.assertRaisesRegex(RuntimeError, 'disable optimization'):
                        exec(code, {'__file__': str(root / 'tools' / name)})
            self.assertEqual('retained', previous.read_text())
        git.assert_not_called()


if __name__ == '__main__':
    main()

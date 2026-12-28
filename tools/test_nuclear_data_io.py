from pathlib import Path
import tempfile
import unittest
from unittest.mock import patch

from nuclear_data_io import publish_generated, recovery_quantities
from ponder import Stage, baffle_passages


class NuclearDataIoTest(unittest.TestCase):
    def test_recovery_probability_is_not_rounded_to_a_whole_percent(self):
        stack = {'item': 'fission_reactors:graphite_dust', 'count': 2}
        guaranteed = recovery_quantities([stack, stack], 'fission_reactors:')
        changed = recovery_quantities([stack, stack | {'chance': 0.996}], 'fission_reactors:')
        self.assertEqual(2, guaranteed['graphite_dust', 2, 1.0])
        self.assertNotEqual(guaranteed, changed)
        self.assertEqual(1, changed['graphite_dust', 2, 0.996])

    def test_baffle_illustration_gives_both_tube_runs_distinct_port_pairs(self):
        stage = Stage(7)
        baffle_passages(stage, 'copper_heat_exchanger_tube')
        for z in (1, 2, 4, 5):
            self.assertEqual('heat_exchanger_inlet', stage.blocks[(0, 1, z)])
            self.assertEqual('heat_exchanger_outlet', stage.blocks[(6, 1, z)])
            hot = z in (1, 5)
            group = 'tube' if hot else 'shell'
            self.assertIn((0, 1, z), stage.groups[group])
            self.assertIn((6, 1, z), stage.groups[group])
            for x in range(1, 6):
                self.assertEqual('copper_heat_exchanger_tube' if hot else None, stage.blocks.get((x, 1, z)))

    def test_failed_install_restores_last_success_and_retries(self):
        with tempfile.TemporaryDirectory() as folder:
            root = Path(folder)
            production, staged = root / 'nuclear', root / 'staged'
            production.mkdir()
            (production / 'old').write_text('previous')
            staged.mkdir()
            (staged / 'new').write_text('complete')
            original_rename = Path.rename

            def fail_install(path, target):
                if path == staged:
                    raise OSError('synthetic failure')
                return original_rename(path, target)

            with patch.object(Path, 'rename', fail_install), self.assertRaisesRegex(OSError, 'synthetic failure'):
                publish_generated(staged, production)
            self.assertEqual('previous', (production / 'old').read_text())
            self.assertTrue(staged.is_dir())
            publish_generated(staged, production)
            self.assertEqual(['new'], sorted(path.name for path in production.iterdir()))
            self.assertFalse(production.with_name('nuclear.previous').exists())


if __name__ == '__main__':
    unittest.main()

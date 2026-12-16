"""Manually derived checks of the independent reference, including mutation detection."""
import tempfile
import unittest
from fractions import Fraction
from pathlib import Path
import verify

PROJECT = Path(__file__).resolve().parents[1]


class ReferenceTest(unittest.TestCase):
    def test_manual_fixture_and_expected_csvs(self):
        totals, report = verify.aggregate(PROJECT / 'fixtures/manual.csv')
        self.assertEqual(5, report['records'])
        self.assertEqual([26000, 640, Fraction(937, 10), 27], totals['CMP001'])
        self.assertEqual([16500, 270, Fraction(59), 9], totals['CMP002'])
        self.assertEqual([5000, 60, Fraction(15), 3], totals['CMP003'])
        verify.verify(totals, PROJECT / 'fixtures/manual-expected')

    def test_rounding_is_half_up_and_spend_is_exact(self):
        self.assertEqual('0.0001', verify.rounded(Fraction(1, 20000), 4))
        self.assertEqual('1.01', verify.rounded(Fraction(201, 200), 2))
        self.assertEqual('0.10', verify.exact_spend(Fraction(1, 10)))
        self.assertEqual('0.001', verify.exact_spend(Fraction(1, 1000)))

    def test_weighted_fixture(self):
        totals, _ = verify.aggregate(PROJECT / 'fixtures/weighted.csv')
        self.assertEqual([100, 5, Fraction(18), 10], totals['A'])
        verify.verify(totals, PROJECT / 'fixtures/weighted-expected')

    def test_exact_ranking_precedes_rounding_and_zero_exclusions(self):
        totals = {'A': [1000000, 100001, Fraction('10.004'), 1],
                  'Z': [1000000, 100002, Fraction('10.003'), 1],
                  'none': [0, 0, Fraction(0), 0]}
        for metric in ('ctr', 'cpa'):
            self.assertEqual(['Z', 'A'], [row[0] for row in verify.expected_rows(totals, metric)])

    def test_ties_and_boundary(self):
        totals = {f'C{i:02d}': [10, 1, Fraction(1), 1] for i in range(12, -1, -1)}
        for metric in ('ctr', 'cpa'):
            self.assertEqual([f'C{i:02d}' for i in range(10)], [row[0] for row in verify.expected_rows(totals, metric)])

    def test_detects_wrong_membership_order_totals_and_format(self):
        totals, _ = verify.aggregate(PROJECT / 'fixtures/manual.csv')
        with tempfile.TemporaryDirectory() as folder:
            output = Path(folder)
            originals = {name: (PROJECT / 'fixtures/manual-expected' / name).read_text()
                         for name in ('top10_ctr.csv', 'top10_cpa.csv')}
            for name in originals:
                for old, new in [('CMP001', 'UNKNOWN'), ('26000', '26001'), ('0.0246', '0.02460')]:
                    for path, text in originals.items():
                        (output / path).write_text(text)
                    (output / name).write_text(originals[name].replace(old, new, 1))
                    with self.assertRaises(ValueError):
                        verify.verify(totals, output)
                for path, text in originals.items():
                    (output / path).write_text(text)
                lines = originals[name].splitlines()
                lines[1], lines[2] = lines[2], lines[1]
                (output / name).write_text('\n'.join(lines) + '\n')
                with self.assertRaises(ValueError):
                    verify.verify(totals, output)


if __name__ == '__main__':
    unittest.main()

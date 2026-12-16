"""Independent streaming oracle: Python csv, integer/Fraction arithmetic, no Java code.

Default mode recomputes all totals from the original CSV, hashing its bytes in
the same pass. No precomputed totals are required. Python 3.10+; standard library.
"""
import argparse
import csv
import hashlib
import io
import json
import time
from fractions import Fraction
from pathlib import Path

INPUT_HEADER = ['campaign_id', 'date', 'impressions', 'clicks', 'spend', 'conversions']
OUTPUT_HEADER = ['campaign_id', 'total_impressions', 'total_clicks', 'total_spend', 'total_conversions', 'CTR', 'CPA']


class HashedReader(io.RawIOBase):
    def __init__(self, source):
        self.source = source
        self.digest = hashlib.sha256()
        self.size = 0

    def readable(self):
        return True

    def readinto(self, buffer):
        size = self.source.readinto(buffer)
        if size:
            self.digest.update(memoryview(buffer)[:size])
            self.size += size
        return size


def aggregate(source):
    totals = {}
    count = 0
    with Path(source).open('rb', buffering=0) as raw:
        hashed = HashedReader(raw)
        with io.TextIOWrapper(io.BufferedReader(hashed, 1024 * 1024), encoding='utf-8-sig', newline='') as text:
            reader = csv.DictReader(text, strict=True)
            if len(reader.fieldnames or []) != 6 or set(reader.fieldnames) != set(INPUT_HEADER):
                raise ValueError('Unexpected input header')
            for row in reader:
                if None in row or any(value is None or value == '' for value in row.values()):
                    raise ValueError(f'Incomplete input record {count + 2}')
                count += 1
                values = [int(row['impressions']), int(row['clicks']), Fraction(row['spend']), int(row['conversions'])]
                if any(value < 0 for value in values):
                    raise ValueError(f'Negative input record {count + 1}')
                campaign = totals.setdefault(row['campaign_id'], [0, 0, Fraction(0), 0])
                for i, value in enumerate(values):
                    campaign[i] += value
    return totals, {'records': count, 'campaigns': len(totals), 'input_bytes': hashed.size,
                    'input_sha256': hashed.digest.hexdigest()}


def rounded(value, digits):
    """HALF_UP for non-negative rationals, entirely in integer arithmetic."""
    unit = 10 ** digits
    quotient, remainder = divmod(value.numerator * unit, value.denominator)
    quotient += 2 * remainder >= value.denominator
    return f'{quotient // unit}.{quotient % unit:0{digits}d}'


def exact_spend(value):
    denominator = value.denominator
    twos = fives = 0
    while denominator % 2 == 0:
        denominator //= 2
        twos += 1
    while denominator % 5 == 0:
        denominator //= 5
        fives += 1
    if denominator != 1:
        raise ValueError('Spend was not a terminating decimal')
    digits = max(2, twos, fives)
    unit = 10 ** digits
    integer = value.numerator * unit // value.denominator
    return f'{integer // unit}.{integer % unit:0{digits}d}'


def expected_rows(totals, metric):
    denominator = 0 if metric == 'ctr' else 3
    eligible = [(name, values) for name, values in totals.items() if values[denominator] > 0]
    def key(item):
        name, (impressions, clicks, spend, conversions) = item
        ratio = Fraction(clicks, impressions) if metric == 'ctr' else spend / conversions
        # Java String.compareTo orders UTF-16 code units, not Unicode code points.
        return (-ratio if metric == 'ctr' else ratio, name.encode('utf-16-be', errors='surrogatepass'))
    rows = []
    for name, (impressions, clicks, spend, conversions) in sorted(eligible, key=key)[:10]:
        rows.append([name, str(impressions), str(clicks), exact_spend(spend), str(conversions),
                     rounded(Fraction(clicks, impressions), 4) if impressions else 'null',
                     rounded(spend / conversions, 2) if conversions else 'null'])
    return rows


def verify(totals, output):
    hashes = {}
    for metric in ('ctr', 'cpa'):
        path = Path(output) / f'top10_{metric}.csv'
        with path.open(encoding='utf-8', newline='') as stream:
            actual = list(csv.reader(stream, strict=True))
        expected = [OUTPUT_HEADER] + expected_rows(totals, metric)
        if len(actual) != len(expected):
            raise ValueError(f'{path.name}: expected {len(expected)-1} rows, found {len(actual)-1}')
        for number, (found, wanted) in enumerate(zip(actual, expected), start=1):
            if found != wanted:
                raise ValueError(f'{path.name} record {number}: expected {wanted!r}, found {found!r}')
        hashes[path.name] = hashlib.sha256(path.read_bytes()).hexdigest()
    return hashes


def main():
    parser = argparse.ArgumentParser(description=__doc__)
    parser.add_argument('--input', required=True, type=Path)
    parser.add_argument('--output', required=True, type=Path)
    parser.add_argument('--report', type=Path)
    args = parser.parse_args()
    started = time.perf_counter()
    totals, report = aggregate(args.input)
    report['output_sha256'] = verify(totals, args.output)
    report['global_totals'] = {key: str(sum(values[i] for values in totals.values()))
                               for i, key in enumerate(('impressions', 'clicks', 'spend', 'conversions'))}
    report['global_totals']['spend'] = exact_spend(sum((v[2] for v in totals.values()), Fraction(0)))
    report['elapsed_seconds'] = round(time.perf_counter() - started, 6)
    report['verification'] = 'PASS: independently recomputed from CSV; membership, order, totals and formatted fields match'
    rendered = json.dumps(report, indent=2)
    if args.report:
        args.report.parent.mkdir(parents=True, exist_ok=True)
        args.report.write_text(rendered + '\n', encoding='utf-8')
    print(rendered)


if __name__ == '__main__':
    main()

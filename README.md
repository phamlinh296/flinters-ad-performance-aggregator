# Ad Performance Aggregator

A Java 21 CLI that streams advertising records, aggregates them by campaign and writes the ten highest CTRs and ten lowest CPAs.
The [original Flinters challenge](https://github.com/flinters-vietnam/recruitment/blob/33c14bbf64228b456e3842851a12c4feb96216ae/fv-sec-001-software-engineer-challenge/README.md) is also preserved in [docs/challenge.md](docs/challenge.md).

## Prerequisites and quick start

- JDK 21 with `java` on PATH.
- Internet access for the first build. Maven Wrapper 3.3.4 downloads Maven 3.9.16; Maven need not be installed.
- Python 3.11+ only for the optional independent verification and benchmark scripts.

From the repository root, in PowerShell:

```powershell
$env:MAVEN_USER_HOME = Join-Path (Get-Location).Path '.maven-cache'
.\mvnw.cmd -B verify
java -Xms64m -Xmx256m -jar target/ad-performance-aggregator.jar --input fixtures/manual.csv --output verification-runs/manual
python -B scripts/verify.py --input fixtures/manual.csv --output verification-runs/manual
```

On Linux/macOS, use `MAVEN_USER_HOME="$PWD/.maven-cache" sh mvnw -B verify`, then the same Java/Python commands.
Windows execution is verified; Linux/macOS execution is not claimed as tested.

## Prepare the original dataset

The 1 GB CSV and its ZIP are excluded from this repository. Download the immutable challenge dataset and verify it before extraction:

```powershell
New-Item -ItemType Directory -Force data | Out-Null
curl.exe -fL 'https://media.githubusercontent.com/media/flinters-vietnam/recruitment/33c14bbf64228b456e3842851a12c4feb96216ae/fv-sec-001-software-engineer-challenge/ad_data.csv.zip' -o data/ad_data.csv.zip
if ($LASTEXITCODE -ne 0) { throw 'Download failed' }
$datasetHash = (Get-FileHash -Algorithm SHA256 -LiteralPath data/ad_data.csv.zip).Hash.ToLowerInvariant()
if ($datasetHash -ne '18264bc95be8ce8fb49c219f9ea3f385071fa0f942387982ad89a55f97d90deb') { throw 'Dataset checksum mismatch' }
Expand-Archive -LiteralPath data/ad_data.csv.zip -DestinationPath data
java -Xms64m -Xmx256m -jar target/ad-performance-aggregator.jar --input data/ad_data.csv --output results
```

CSV identity: **1,043,304,870 bytes**, SHA-256 `4e9c87cc0b408f043917f5f7ee0101ba09899ad79f154358e9a2da374cfd60eb`.
The inspected dataset contains **26,843,544 records and 50 campaigns**. Per-campaign row counts range from 535,157 to 539,392.
No malformed records, empty fields, invalid dates or negative values were found. Spend has one or two decimal places in this dataset; the application does not impose that precision limit.

## CLI and output

```text
java -jar target/ad-performance-aggregator.jar --input <csv> --output <directory>
java -jar target/ad-performance-aggregator.jar --help
```

Both arguments are required. Unknown or duplicate arguments fail. Existing results can be replaced on reruns.
Exit codes: `0` success/help, `2` invalid arguments, `1` processing or I/O failure.

Input header (the six unique columns may be reordered):

```csv
campaign_id,date,impressions,clicks,spend,conversions
```

The included original-dataset outputs are [results/top10_ctr.csv](results/top10_ctr.csv) and [results/top10_cpa.csv](results/top10_cpa.csv).
Both have this exact schema:

```csv
campaign_id,total_impressions,total_clicks,total_spend,total_conversions,CTR,CPA
```

All records contribute once to their exact campaign ID across all dates; there is no deduplication or date filtering.
CTR = total clicks / total impressions; CPA = total spend / total conversions. Neither is an average of per-record rates.
Top CTR is descending; Top CPA is ascending. Each list has at most ten eligible campaigns.

## Architecture and decisions

```text
CLI/path checks -> CSV validation + streaming HashMap aggregation
                -> exact full sort -> Top 10 -> staged CSV writes -> replacement
```

| Class / method | Responsibility |
|---|---|
| `Main.run` | Arguments, orchestration, exit codes, success timings |
| `CsvAggregator.aggregate` | Decode/parse/validate one record at a time and aggregate |
| `CampaignTotals.add` | Checked integer totals and exact decimal spend |
| `CampaignRanking.select` | Eligibility, exact ranking, deterministic ties, Top 10 |
| `ResultWriter.write` | Formatting, CSV escaping, temporary files and replacement |

Expected time is **O(B + C log C)** and retained aggregation memory **O(C)**, plus the current record/buffers and sorting references; B is input bytes and C is unique campaigns.

- **Streaming and HashMap:** nearly 27 million records need not be retained when only 50 campaign accumulators are needed. Memory follows campaign cardinality, not just file size.
- **Full sort:** two sorts of 50 aggregates are simple and cheap. A bounded heap would not reduce aggregation memory and adds little value here.
- **Checked long:** a real campaign has 13,752,458,089 impressions, exceeding 32-bit `int`; overflow beyond signed 64-bit fails explicitly.
- **BigDecimal:** spend is parsed from text and added without rounding or a finite-precision context; it never passes through `double` or a fixed-cent representation.
- **Exact ranking:** CTR uses `BigInteger` cross-products and CPA uses exact `BigDecimal` cross-products. Division/rounding happens only when rendering output.
- **Single thread:** the measured baseline fits this workload; no measured need justifies parallel merging or a custom parser. Reading/parsing/validation/aggregation are timed together, so no individual method is claimed as the bottleneck.

Runtime library: Apache Commons CSV **1.14.1** (transitive Commons IO **2.20.0**, Commons Codec **1.19.0**).
It handles quoting/escaping while the application iterates records. CLI handling uses standard Java APIs.
JUnit Jupiter **5.11.4** is test-only. Compiler, Surefire and Shade plugin versions are pinned in `pom.xml`; Shade builds one executable JAR.

## Validation policies and output safety

The challenge leaves several edge cases unspecified. These are the documented policies:

| Case | Behavior |
|---|---|
| Zero aggregate conversions | CPA is `null`; excluded from CPA ranking, still eligible for CTR |
| Zero aggregate impressions | CTR is `null`; excluded from CTR ranking, still eligible for CPA |
| Exact metric tie | Campaign ID ascending via Java `String.compareTo` (UTF-16 code units) |
| Display | CTR 4 decimal places, CPA 2, `HALF_UP`; CTR is a ratio, not a percentage |
| Total spend | Exact decimal, no exponent, minimum 2 places; redundant trailing fractional zeros removed |
| CSV/encoding | Comma-separated, double-quote escaping, quoted/multiline fields, LF/CRLF; strict UTF-8 with optional initial BOM |
| Invalid input | Fail fast for malformed CSV, missing/unknown/duplicate columns, missing fields, invalid dates, negative or invalid numbers |
| Empty input | Empty file/blank record fails; header-only input produces header-only outputs |

IDs are not trimmed or case-folded and must not be blank. Dates must be valid `YYYY-MM-DD`.
Counters must be non-negative signed-64-bit integers; spend must be a finite non-negative decimal.
No extra rules such as clicks <= impressions or conversions <= clicks are imposed.
Field errors identify the logical CSV record and field; header is record 1. Buffered parser/decoder failures report the record at or after which reading failed.

Input processing and both temporary CSV writes finish before existing results are replaced.
Input/output aliases, including hard links, and output symlink/directory targets are rejected.
Readers/writers are closed and temporary cleanup is attempted on failure. A success summary is printed only after both files finish.
Individual moves are atomic where supported, with a normal replacement fallback. **The pair is not transactional:** a failure/crash between moves may leave files from different runs. Reported failures return nonzero and warn about a possibly mixed pair; rerun after resolving the error.
Concurrent writers/path mutation are unsupported; crash-left temporary files may need manual cleanup.

## Tests and independent verification

```powershell
.\mvnw.cmd -B verify
python -B -m unittest discover -s scripts -p 'test_*.py' -v
python -B scripts/verify.py --input fixtures/manual.csv --output fixtures/manual-expected
python -B scripts/verify.py --input fixtures/weighted.csv --output fixtures/weighted-expected
python -B scripts/verify.py --input data/ad_data.csv --output results --report verification-runs/full-verification.json
```

The Java suite includes aggregation/nonconsecutive rows, weighted metrics, overflow, sub-cent precision, exact ties,
zero denominators, quoting/UTF-8/schema errors, reruns/path collisions and a real CLI subprocess.
A focused regression checks Top-10 membership when ranks 10/11 differ exactly but both metrics display identically.
Static expected fixtures are hand calculated: the weighted case gives CTR `(5+0)/(10+90)=0.0500`, not `0.2500`, and CPA `(9+9)/(1+9)=1.80`, not `5.00`.

The independent Python oracle uses `csv`, unlimited integers and `Fraction`, without Java production code or precomputed expected JSON.
It hashes and rescans the input, checks both outputs' membership/order/totals/numeric text, and has its own fixture and corruption-detection tests.
The original full rescan passed; [its report](evidence/independent-verification.json) is preserved.
The separate technical reviewer checked that method, fixtures, identity and evidence links; they did **not** rerun the full rescan or benchmarks.
Final fixture/build checks and the acceptance audit are in [docs/verification.md](docs/verification.md).

## Measured performance

Original uncompressed CSV; Windows 11 build 26300, AMD Ryzen 7 PRO 7840HS, 16 logical processors, 31.28 GiB RAM, Oracle JDK 21.0.2/G1.
These are preserved measurements of the verified baseline, not new measurements after repository reorganization.

| Heap ceiling | Wall seconds, runs 1 / 2 / 3 | Median wall / application seconds | Median records/s | Median MiB/s | Maximum peak working set |
|---|---|---:|---:|---:|---:|
| 256 MiB | 28.670850 / 28.695407 / 28.770456 | 28.695407 / 28.488756 | 935,465 | 34.67 | 123.87 MiB |
| 128 MiB | 33.521973 / 30.315755 / 34.689918 | 33.521973 / 33.312212 | 800,775 | 29.68 | 113.93 MiB |

Commands and all per-run measurements: [256 MiB](evidence/benchmark-256m.json), [128 MiB](evidence/benchmark-128m.json).
Every run processed 26,843,544 records / 50 campaigns / zero invalid records and produced identical output hashes.
At 256 MiB, logged GC pauses totaled 0.349–0.370 seconds per run and no Full GC occurred; this excludes concurrent GC CPU/allocation costs.
The 128 MiB runs demonstrate successful operation with a lower heap ceiling, but varied more in time; the experiment does not isolate heap size as the cause.

```powershell
python scripts/benchmark.py --input data/ad_data.csv --heap 256 --runs 3 --gc-log --report verification-runs/benchmark-256m.json
python scripts/benchmark.py --input data/ad_data.csv --heap 128 --runs 3 --gc-log --report verification-runs/benchmark-128m.json
```

The harness resolves `java.home` to measure the actual JVM rather than Oracle's PATH launcher.
It hashes input outside timing, discards one full-file process to prime the OS cache, then runs three fresh JVMs sequentially.
Discarded runs were 28.640023 and 36.071187 seconds respectively. Cache residency is not guaranteed; this is not a controlled cold-cache benchmark.
Wall time includes startup/preflight/shutdown; application time covers aggregation through output completion. Their difference does not isolate startup.
Each JVM performs its own JIT warm-up; a discarded JVM cannot warm the next JVM's JIT. No steady-state in-process timing is claimed.
Memory is Windows `GetProcessMemoryInfo.PeakWorkingSetSize`, queried during execution and after exit; all final queries succeeded.
It is an OS resident-memory metric, **not measured Java heap usage**. `-Xmx` is a ceiling, not actual consumption.
Runs used consistent GC logging and no concurrent verifier; OneDrive/background activity was not controlled.

## Limitations and optional tooling

Aggregation memory grows with unique campaigns. If cardinality outgrows the heap, measure it and consider partitioned/disk aggregation; this is unnecessary for the observed 50 campaigns.
Signed-64-bit counter limits, non-transactional output pairs and resource limits still apply.
Cold-cache/high-cardinality performance, method-level profiling and Linux/macOS execution are unverified.
The simple [GitHub Actions workflow](.github/workflows/ci.yml) builds/tests and verifies small fixtures without downloading the dataset; hosted execution awaits publication.
Docker is deferred: the available Docker client could not connect to a running engine, so no Docker build/execution is claimed.

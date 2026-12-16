# Verification and acceptance audit

## Final checks in this repository layout

The root-level source directory was built on Windows 11 with Oracle JDK 21.0.2.
It initially contained neither `target/` nor a Maven cache. The official Wrapper downloaded Maven and all dependencies into a new independent cache over the network.
This verifies fresh-directory setup, not a remote Git clone or hosted CI run.

```powershell
$env:MAVEN_USER_HOME = Join-Path (Get-Location).Path '.maven-cache'
.\mvnw.cmd -B verify
python -B -m unittest discover -s scripts -p 'test_*.py' -v
python -B scripts/verify.py --input fixtures/manual.csv --output fixtures/manual-expected
python -B scripts/verify.py --input fixtures/weighted.csv --output fixtures/weighted-expected
java -Xms64m -Xmx256m -jar target/ad-performance-aggregator.jar --input fixtures/manual.csv --output verification-runs/manual
python -B scripts/verify.py --input fixtures/manual.csv --output verification-runs/manual
java -Xms64m -Xmx256m -jar target/ad-performance-aggregator.jar --input fixtures/weighted.csv --output verification-runs/weighted
python -B scripts/verify.py --input fixtures/weighted.csv --output verification-runs/weighted
```

Observed results: **BUILD SUCCESS; 37 Java tests, zero failures/errors/skips; 6 Python tests pass**.
Both executable fixture outputs match the static hand-calculated expectations and the independent oracle.
Both CLI commands were repeated with the same output directories; replacement succeeded and contents remained correct.
`--help` also returned exit 0. Machine-readable commands/results: [final-checks.json](../evidence/final-checks.json).

The single added regression test checks both Top-10 lists at the 10/11 boundary. Nine clear winners precede two candidates:

| Candidate | Exact CTR | Exact CPA | Rendered CTR | Rendered CPA |
|---|---:|---:|---:|---:|
| A_ROUNDED_TIE | 0.100001 | 10.004 | 0.1000 | 10.00 |
| Z_EXACT_WINNER | 0.100002 | 10.003 | 0.1000 | 10.00 |

`Z_EXACT_WINNER` must occupy rank 10 in both lists despite its later ID. A comparator using rounded display values would choose incorrectly.
No production Java file changed. No extra writer abstraction or platform-dependent failure test was added.
Second-output replacement failure, cleanup and recovery were exercised in the separate independent review; that check is not represented as a new final-suite execution.

## Identity and reuse of expensive measurements

The new build has the **same JAR bytes** as the reviewed and benchmarked baseline:

```text
b2692a56a83fb290f2696dbdb576b3ecfd3aeb4f8c04f0494995380f526598af
```

All five production source hashes also match. The original result CSV bytes, dataset identities, both benchmark reports and full verification report agree.
Test-only/layout/documentation changes therefore did not require another 1 GB scan or benchmark. No new full-dataset performance/verification run is claimed here.

The original full Python rescan used exact `Fraction` arithmetic, read all 26,843,544 records and checked both CSVs.
The separate reviewer verified reliability through method/fixture/identity/evidence checks and additional small fixtures; they did not repeat that full rescan or the benchmarks.

| Original full-run total | Value |
|---|---:|
| Impressions | 684559036399 |
| Clicks | 18810677438 |
| Spend | 19754958914.55 |
| Conversions | 1021132999 |

The measured 256/128 MiB results and commands are preserved unchanged in [benchmark-256m.json](../evidence/benchmark-256m.json) and [benchmark-128m.json](../evidence/benchmark-128m.json).
Input preparation and profiling observations are historical evidence. In particular, `profile.json` retains its original inspection command, not a script path in this reorganized repository.
Use `scripts/verify.py` from the README to independently recompute correctness in this layout.

## Requirement audit

| Requirement | Final deliverable | Verification evidence | Status | Remaining limitation |
|---|---|---|---|---|
| Exact campaign aggregation | `CsvAggregator`, `CampaignTotals` | Manual/weighted/nonconsecutive tests; original full oracle | Verified | Counters beyond signed 64-bit fail |
| CTR/CPA from aggregate totals | Exact totals and metric logic | Hand-calculated weighted fixture; reference checks | Verified | Undefined metrics use documented policies |
| Correct Top 10 membership/order | `CampaignRanking` | Ties, overflow and new 10/11 regression; full report | Verified | Ties follow UTF-16 ID order |
| Required output files/schema | `results/top10_ctr.csv`, `results/top10_cpa.csv` | Byte hashes, reference fields, static CSV expectations | Verified | Display rounding is documented |
| CLI and runnable JAR | `Main`, Maven Wrapper/POM | Actual fixture JAR invocations, reruns, help and subprocess tests | Verified | Windows tested |
| Readability/maintainability | Five focused production classes | Independent review; production bytes preserved | Reviewed | No claim of human candidate code review |
| Error handling/data integrity | Validation, checked arithmetic, staged writes | Invalid CSV/schema/numbers/UTF-8, collision/I/O/rerun tests | Verified within tested cases | Not every disk-full/read/symlink failure injected |
| Large-file performance/memory | Streaming O(C) aggregation | Original uncompressed CSV benchmark at 256/128 MiB heap ceilings | Verified for observed dataset | Only 50 campaigns; cache/background activity uncontrolled |
| Tests | JUnit and independent Python tests | 37 Java + 6 Python pass here | Verified | Counts alone do not establish correctness |
| Independent correctness | `scripts/verify.py` and fixtures | Separate fraction oracle; original full report and final small fixture checks | Verified with evidence reuse | Full rescan not repeated in final phase |
| Documented decisions | Root README | Compared with unchanged implementation and evidence | Complete | Method-level hotspot profile unavailable |
| Reproducible setup | Wrapper, pinned POM, root layout | Fresh build with independent empty cache and network resolution | Verified on Windows | No remote clean-clone or other-OS execution claimed |
| AI prompt history | Root `PROMPTS.md` | User-supplied submission file is present | Present | Fidelity to original conversation inputs is not verified by runtime checks |
| Local Git handoff | New standalone repository with explicit staged source allowlist | Root/index/ignore/staged-blob checks | Ready for user review | Commit, remote, visibility and publication require user action |
| GitHub repository link | User publication step | No remote action performed | Pending user action | Required final email submission remains manual |

## Tooling and limits

- CI: simple Windows GitHub Actions build/tests/fixture verification workflow supplied; no hosted execution yet and no large dataset download in CI.
- Docker: client 28.0.4 was present, but an outside-sandbox engine check failed because no Docker engine pipe was available. Dockerfile/build/execution are deferred rather than claimed verified.
- A final-check helper initially decoded a UTF-16LE PowerShell build log as UTF-8; the log decoder was corrected. The underlying 37-test build had succeeded; no application test failed.
- High-cardinality stress tests, controlled cold-cache measurements, method-level profiling and Linux/macOS execution remain unperformed.
- Output files are replaced individually, not as a crash-atomic pair. Concurrent writers/path mutation are unsupported.

No confirmed application defect or further optimization requirement was identified by these checks. No assessment score or guaranteed outcome is claimed.

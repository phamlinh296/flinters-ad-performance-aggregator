"""Sequential fresh-JVM benchmark; Windows OS memory counters; no external packages."""
import argparse
import ctypes
import hashlib
import json
import os
import platform
import re
import statistics
import subprocess
import time
from pathlib import Path
from ctypes import wintypes


class ProcessMemoryCounters(ctypes.Structure):
    _fields_ = [('cb', wintypes.DWORD), ('PageFaultCount', wintypes.DWORD)] + [
        (name, ctypes.c_size_t) for name in ('PeakWorkingSetSize', 'WorkingSetSize', 'QuotaPeakPagedPoolUsage',
        'QuotaPagedPoolUsage', 'QuotaPeakNonPagedPoolUsage', 'QuotaNonPagedPoolUsage', 'PagefileUsage', 'PeakPagefileUsage')]


def memory(process):
    if os.name != 'nt':
        return None
    counters = ProcessMemoryCounters()
    counters.cb = ctypes.sizeof(counters)
    function = ctypes.WinDLL('psapi', use_last_error=True).GetProcessMemoryInfo
    function.argtypes = [wintypes.HANDLE, ctypes.POINTER(ProcessMemoryCounters), wintypes.DWORD]
    function.restype = wintypes.BOOL
    if function(wintypes.HANDLE(int(process._handle)), ctypes.byref(counters), counters.cb):
        return counters.PeakWorkingSetSize
    return None


def sha256(path):
    with path.open('rb') as stream:
        return hashlib.file_digest(stream, 'sha256').hexdigest()


def gc_summary(path):
    pauses = []
    full = 0
    for line in path.read_text(encoding='utf-8').splitlines():
        match = re.search(r'GC\(\d+\).*Pause.* ([0-9.]+)ms$', line)
        if match:
            pauses.append(float(match.group(1)))
            full += 'Pause Full' in line
    return {'pause_events': len(pauses), 'full_gc_events': full,
            'sum_reported_pause_ms': round(sum(pauses), 3),
            'max_reported_pause_ms': max(pauses, default=0),
            'scope': 'Sum of logged GC pause durations; excludes concurrent GC CPU and allocation cost'}


def run(args, label):
    output = args.work / label
    output.mkdir(parents=True, exist_ok=True)
    command = [args.java, '-Xms64m', f'-Xmx{args.heap}m']
    if args.gc_log:
        # Keep the log path relative to avoid Windows drive-colon escaping in -Xlog.
        command.append(f'-Xlog:gc:file={args.work.as_posix()}/{label}-gc.log:time,level,tags')
    command += ['-jar', str(args.jar), '--input', str(args.input), '--output', str(output)]
    log = args.work / f'{label}.log'
    peak = 0
    started = time.perf_counter()
    with log.open('w', encoding='utf-8') as sink:
        process = subprocess.Popen(command, stdout=sink, stderr=subprocess.STDOUT)
        while process.poll() is None:
            peak = max(peak, memory(process) or 0)
            time.sleep(0.05)
        elapsed = time.perf_counter() - started
        final_memory = memory(process)
        peak = max(peak, final_memory or 0)
    if process.returncode:
        raise RuntimeError(f'{label}: exit {process.returncode}; see {log}')
    stdout = log.read_text(encoding='utf-8').strip()
    stats = dict(token.split('=', 1) for token in stdout.split() if '=' in token)
    result = {'label': label, 'command': command, 'wall_seconds': round(elapsed, 6),
              'application_stats': stats, 'peak_working_set_bytes': peak or None,
              'memory_final_query_succeeded': final_memory is not None,
              'output_sha256': {name: sha256(output / name) for name in ('top10_ctr.csv', 'top10_cpa.csv')}}
    result['records_per_second_wall'] = int(stats['records']) / elapsed
    result['mib_per_second_wall'] = args.input.stat().st_size / (1024 * 1024) / elapsed
    if args.gc_log:
        result['gc'] = gc_summary(args.work / f'{label}-gc.log')
    print(json.dumps(result), flush=True)
    return result


def main():
    parser = argparse.ArgumentParser(description=__doc__)
    parser.add_argument('--input', type=Path, required=True)
    parser.add_argument('--jar', type=Path, default=Path('target/ad-performance-aggregator.jar'))
    parser.add_argument('--java', default='java')
    parser.add_argument('--heap', type=int, default=256)
    parser.add_argument('--runs', type=int, default=3)
    parser.add_argument('--work', type=Path, default=Path('benchmark-runs'))
    parser.add_argument('--report', type=Path, default=Path('evidence/benchmark-256m.json'))
    parser.add_argument('--gc-log', action='store_true')
    args = parser.parse_args()
    # Oracle's PATH entry can be a launcher which spawns another java.exe.
    # Query java.home, then launch the JVM executable directly so memory belongs
    # to the application process rather than to that small launcher.
    settings = subprocess.run([args.java, '-XshowSettings:properties', '-version'],
                              capture_output=True, text=True, check=True)
    java_home = next(line.split('=', 1)[1].strip() for line in settings.stderr.splitlines()
                     if line.strip().startswith('java.home ='))
    args.java = str(Path(java_home) / 'bin' / ('java.exe' if os.name == 'nt' else 'java'))
    if args.runs < 1 or args.heap < 64:
        parser.error('runs must be positive and heap must be at least 64 MiB')
    if args.gc_log and (args.work.is_absolute() or ':' in str(args.work)):
        parser.error('--gc-log requires a relative --work path without a drive colon')
    args.work.mkdir(parents=True, exist_ok=True)
    # Hashing is outside timing; it also reads the input into the OS cache where possible.
    identity = {'bytes': args.input.stat().st_size, 'sha256': sha256(args.input)}
    discarded = run(args, f'heap{args.heap}-cache-prime')
    runs = [run(args, f'heap{args.heap}-run{i}') for i in range(1, args.runs + 1)]
    if any(r['output_sha256'] != discarded['output_sha256'] for r in runs):
        raise RuntimeError('Output hashes differ across runs')
    report = {'input': identity, 'jar_sha256': sha256(args.jar), 'heap_limit_mib': args.heap,
              'heap_initial_mib': 64, 'os': platform.platform(), 'logical_processors': os.cpu_count(),
              'processor_identifier': os.environ.get('PROCESSOR_IDENTIFIER'),
              'java_version': subprocess.run([args.java, '-version'], capture_output=True, text=True, check=True).stderr.strip(),
              'methodology': 'Input hashed before timing; one discarded full-file fresh-JVM run primes OS cache. Each measured run starts a new JVM: startup and within-run JIT/GC are included. No persistent JVM or isolated steady-state JIT measurement. Cache residency is not guaranteed. Runs sequential; no verifier running concurrently.',
              'memory_metric': 'Windows GetProcessMemoryInfo PeakWorkingSetSize, queried every 50ms and after exit with retained process handle; if final query fails this is an observed lower bound. Not JVM heap usage or heap limit.',
              'discarded_run': discarded, 'runs': runs,
              'median_wall_seconds': statistics.median(r['wall_seconds'] for r in runs),
              'median_application_seconds': statistics.median(float(r['application_stats']['total_seconds']) for r in runs),
              'median_records_per_second_wall': statistics.median(r['records_per_second_wall'] for r in runs),
              'median_mib_per_second_wall': statistics.median(r['mib_per_second_wall'] for r in runs),
              'max_peak_working_set_bytes': max((r['peak_working_set_bytes'] or 0) for r in runs) or None}
    args.report.parent.mkdir(parents=True, exist_ok=True)
    args.report.write_text(json.dumps(report, indent=2) + '\n', encoding='utf-8')
    print(f'Saved {args.report}; median wall seconds={report["median_wall_seconds"]:.6f}', flush=True)


if __name__ == '__main__':
    main()

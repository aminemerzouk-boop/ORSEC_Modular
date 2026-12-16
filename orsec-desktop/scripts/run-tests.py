#!/usr/bin/env python3
"""Compile and run the existing executable Java tests; no database writes by default."""
import argparse
import json
import os
from pathlib import Path
import re
import subprocess
import sys
import tempfile
import time


def main():
    parser = argparse.ArgumentParser(description=__doc__)
    parser.add_argument('tests', nargs='*', help='Simple class names; default: all discovered tests')
    parser.add_argument('--project', type=Path, default=Path(__file__).resolve().parents[1])
    parser.add_argument('--classpath', help='Override compiled application/dependency classpath')
    parser.add_argument('--javac', default='javac')
    parser.add_argument('--java', default='java')
    parser.add_argument('--monocle', type=Path, help='Optional JavaFX 21-compatible headless test JAR')
    parser.add_argument('--timeout', type=int, default=300)
    parser.add_argument('--output', type=Path, help='Default: build/validation')
    parser.add_argument('--allow-database-tests', action='store_true',
                        help='Allow existing PostgreSQL test (ONLY on a disposable test instance)')
    args = parser.parse_args()
    project = args.project.resolve()
    output = (args.output or project/'build/validation').resolve()
    output.mkdir(parents=True, exist_ok=True)
    candidates = [project/'build/classes', project/'core/target/classes',
                  project/'core/src/main/resources']
    candidates += list(project.glob('pc0[1-7]/target/classes'))
    candidates += list(project.glob('lib/**/*.jar'))
    candidates += list(project.glob('core/target/dependency/*.jar'))
    cp = args.classpath or os.pathsep.join(str(p) for p in candidates if p.exists())
    if args.monocle:
        cp += os.pathsep + str(args.monocle.resolve())
    sources = sorted((project/'tests').glob('*.java'))
    test_classes = output/'classes'
    test_classes.mkdir(exist_ok=True)
    compile_command = [args.javac, '--release', '17', '-encoding', 'UTF-8',
                       '-cp', cp, '-d', str(test_classes), *map(str, sources)]
    result = subprocess.run(compile_command, capture_output=True, text=True)
    (output/'compile.log').write_text(result.stdout+result.stderr)
    if result.returncode:
        print('Test compilation FAILED; see', output/'compile.log')
        return result.returncode
    results = []
    for source in sources:
        if args.tests and source.stem not in args.tests:
            continue
        package = re.search(r'^package\s+([\w.]+)\s*;', source.read_text(), re.M)
        name = (package.group(1)+'.' if package else '') + source.stem
        if source.stem == 'DatabaseIntegrationTest' and not args.allow_database_tests:
            row = {'test': name, 'status': 'NOT_RUN',
                   'reason': 'Requires a disposable PostgreSQL instance; contains database writes.'}
        else:
            command = [args.java]
            if args.monocle:
                command += ['-Dglass.platform=Monocle', '-Dmonocle.platform=Headless',
                            '-Dheadless.geometry=1920x1200-32', '-Dprism.order=sw',
                            '-Djava.awt.headless=true']
            # Extra isolation for tests which do not set their own home directory.
            with tempfile.TemporaryDirectory(prefix='orsec-test-') as home:
                command += ['-Duser.home='+home, '-cp', str(test_classes)+os.pathsep+cp, name]
                start = time.monotonic()
                try:
                    result = subprocess.run(command, cwd=project, capture_output=True,
                                            text=True, timeout=args.timeout)
                    log = result.stdout+result.stderr
                    status = 'PASS' if result.returncode == 0 else 'FAIL'
                    if status == 'PASS' and re.search(r'Exception in thread|BufferOverflowException|Error:|AssertionError', log):
                        status = 'PASS_WITH_RUNTIME_WARNINGS'
                    row = {'test': name, 'status': status, 'exit_code': result.returncode,
                           'seconds': round(time.monotonic()-start, 2)}
                except subprocess.TimeoutExpired as error:
                    def string(value):
                        return value.decode(errors='replace') if isinstance(value, bytes) else value or ''
                    log = string(error.stdout)+string(error.stderr)
                    row = {'test': name, 'status': 'TIMEOUT', 'seconds': args.timeout}
                (output/(source.stem+'.log')).write_text(log)
        results.append(row)
        (output/'results.json').write_text(json.dumps(results, indent=2)+'\n')
        print(row['status'], name, flush=True)
    return int(any(r['status'] in ('FAIL', 'TIMEOUT') for r in results))


if __name__ == '__main__':
    sys.exit(main())

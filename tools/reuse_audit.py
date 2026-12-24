"""Emit tab-separated Kotlin declaration and call candidates. Run from the repo root."""
import csv
import re
import subprocess
import sys
from collections import defaultdict
from pathlib import Path

ROOTS = ('kotlin/', 'examples/', 'templates/', 'website/', 'tests/')
DECL = re.compile(r'^(?:(?:public|private|internal|inline|suspend|actual|external|operator|tailrec|infix) )*fun\s+(?:<[^\n]+?>\s+)?([\w.]+)\s*\(', re.M)
CALL = re.compile(r'\b(\w+)\s*(?:\(|\{)')
MASK = re.compile(r'""".*?"""|/\*.*?\*/|//[^\n]*|"(?:\\.|[^"\\])*"|\'(?:\\.|[^\'\\])*\'', re.S)
SIGNALS = set("""clickable selectable toggleable MutableInteractionSource collectIsHoveredAsState
collectIsFocusedAsState collectIsPressedAsState FocusRequester requestFocus onPreviewKeyEvent
onKeyEvent BasicTextField Popup Dialog pointerInput onFocusChanged semantics horizontalScroll
verticalScroll rememberScrollState onPlaced onSizeChanged onGloballyPositioned Canvas drawBehind
animateFloatAsState animateColorAsState LaunchedEffect DisposableEffect""".split())


def scan(files):
    calls = defaultdict(list)
    declarations = []
    for path in files:
        raw = Path(path).read_text(encoding='utf-8')
        code = MASK.sub(lambda m: re.sub(r'[^\n]', ' ', m[0]), raw)
        positions = set()
        for match in DECL.finditer(code):
            name = match[1].split('.')[-1]
            positions.add(match.end(1) - len(name))
            depth, end = 1, match.end()
            while depth and end < len(code):
                depth += (code[end] == '(') - (code[end] == ')')
                end += 1
            if depth:
                raise ValueError(path)
            declarations.append((name, path, code.count('\n', 0, match.start()) + 1,
                                 ' '.join(raw[match.start():end].split())))
        for match in CALL.finditer(code):
            if match.start() not in positions:
                calls[match[1]].append(f"{path}:{code.count(chr(10), 0, match.start()) + 1}")
    return declarations, calls


def main():
    paths = subprocess.check_output(['git', 'ls-files', '*.kt'], text=True).splitlines()
    files = [p for p in paths if p.startswith(ROOTS)]
    with open('docs/replication/03-signatures.tsv', encoding='utf-8') as f:
        ids = {r['名称']: r['组件'] for r in csv.DictReader(f, delimiter='\t')}
    with open('docs/replication/reuse-components.tsv', encoding='utf-8') as f:
        for row in csv.DictReader(f, delimiter='\t'):
            name, number = row['名称'], row['历史编号']
            if ids.setdefault(name, number) != number:
                raise ValueError(f'Conflicting historical ID for {name}')
    decls, calls = scan(files)
    out = csv.writer(sys.stdout, delimiter='\t', lineterminator='\n')
    out.writerow(['类型', '历史编号', '名称', '声明与签名', '同名调用数', '候选位置'])
    for name, path, line, signature in decls:
        if path.startswith('kotlin/'):
            out.writerow(['声明', ids.get(name, '') if '/ktpane-ui/' in path else '', name,
                          f'{path}:{line} {signature}', '', ''])
    for name in sorted(SIGNALS | {n for n, p, _, _ in decls if p.startswith('kotlin/')}):
        out.writerow(['调用', ids.get(name, ''), name, '', len(calls[name]), ' '.join(calls[name])])
    print(f'{len(files)} Kotlin files, {len(decls)} top-level declarations', file=sys.stderr)


if __name__ == '__main__':
    main()

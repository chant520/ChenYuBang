#!/usr/bin/env python3
"""Windows 无 Swift 工具链时的 SwiftLint 复刻静态自查（批次 5 开发侧）。

复刻规则：line_length<=120、file_length<=400、type_body_length<=250、
private_over_fileprivate、multiple_closures_with_trailing_closure、括号配对、
import 合法性与 target membership。只读，不修改文件。
"""
from __future__ import annotations

import argparse
import re
import sys
from pathlib import Path

KNOWN_IMPORTS = {
    "SwiftUI", "Foundation", "UIKit", "Combine", "GRDB", "XCTest",
    "CangyuData", "CangyuDesignSystem", "CangyuTokens", "ZIPFoundation",
    "os", "QuartzCore", "CoreGraphics",
}
TARGET_ROOTS = ("Sources/Tokens", "Sources/DesignSystem", "Sources/Data", "Sources/App", "Sources/Features", "Tests")
PAIR = {")": "(", "]": "[", "}": "{"}
OPEN = set(PAIR.values())
CLOSERS = set(PAIR)


def strip_comments_and_strings(line: str) -> str:
    """移除字符串与行注释，降低括号/闭包误报。"""
    out = []
    i = 0
    in_string = False
    while i < len(line):
        ch = line[i]
        if in_string:
            if ch == "\\":
                i += 2
                continue
            if ch == '"':
                in_string = False
            i += 1
            continue
        if ch == '"':
            in_string = True
            i += 1
            continue
        if ch == "/" and i + 1 < len(line) and line[i + 1] == "/":
            break
        out.append(ch)
        i += 1
    return "".join(out)


def check_brackets(lines: list[str]) -> list[tuple[int, str]]:
    issues = []
    stack = []
    for num, raw in enumerate(lines, 1):
        line = strip_comments_and_strings(raw)
        for ch in line:
            if ch in OPEN:
                stack.append((ch, num))
            elif ch in CLOSERS:
                if not stack or stack[-1][0] != PAIR[ch]:
                    issues.append((num, f"括号不配对: 多余 {ch}"))
                else:
                    stack.pop()
    for ch, num in stack:
        issues.append((num, f"括号不配对: 未闭合 {ch}"))
    return issues


def type_body_lengths(lines: list[str]) -> list[tuple[int, str, int]]:
    """粗略统计 class/struct/enum 声明体内的行数（含嵌套）。"""
    declar = re.compile(r"\b(class|struct|enum|extension)\s+\w+")
    results = []
    stack = []
    for num, raw in enumerate(lines, 1):
        line = strip_comments_and_strings(raw)
        stripped = line.strip()
        if declar.search(stripped) and stripped.endswith("{"):
            stack.append((num, stripped.split()[1], 1))
            continue
        if stack:
            name, start, count = stack[-1]
            stack[-1] = (name, start, count + 1)
            if stripped == "}" or stripped.startswith("}"):
                stack.pop()
                if count > 250:
                    results.append((start, name, count))
    return results


def check_multiple_closures(lines: list[str]) -> list[tuple[int, str]]:
    """检测含多个闭包实参却使用尾随闭包的调用。"""
    issues = []
    call_after = re.compile(r"(\b[\w.]+)\((.*)\)\s*\{")
    for num, raw in enumerate(lines, 1):
        line = strip_comments_and_strings(raw)
        if not line.rstrip().endswith("{"):
            continue
        for match in call_after.finditer(line):
            args = match.group(2)
            closure_literals = len(re.findall(r":\s*\{", args))
            if closure_literals >= 1:
                issues.append((num, "multiple_closures_with_trailing_closure"))
    return issues


def check_file(path: Path) -> list[str]:
    text = path.read_text(encoding="utf-8")
    lines = text.splitlines()
    issues = []
    if len(lines) > 400:
        issues.append(f"file_length={len(lines)} > 400")
    for num, line in enumerate(lines, 1):
        if len(line) > 120:
            issues.append(f"L{num}: line_length={len(line)} > 120")
        if re.search(r"\bfileprivate\b", strip_comments_and_strings(line)):
            issues.append(f"L{num}: private_over_fileprivate")
    for num, msg in check_brackets(lines):
        issues.append(f"L{num}: {msg}")
    for num, name, count in type_body_lengths(lines):
        issues.append(f"L{num}: type_body_length({name})={count} > 250")
    for num, msg in check_multiple_closures(lines):
        issues.append(f"L{num}: {msg}")
    for num, line in enumerate(lines, 1):
        match = re.match(r"\s*import\s+([\w.]+)", line)
        if match and match.group(1).split(".")[0] not in KNOWN_IMPORTS:
            issues.append(f"L{num}: unknown import {match.group(1)}")
    rel = path.as_posix()
    if not any(rel.endswith(root) or f"/{root}/" in rel for root in TARGET_ROOTS):
        issues.append("target membership: 文件不在已知 target 路径")
    return issues


def main() -> int:
    parser = argparse.ArgumentParser()
    parser.add_argument("files", nargs="+", help="Swift 文件路径")
    args = parser.parse_args()
    failed = False
    for raw in args.files:
        path = Path(raw)
        if not path.exists():
            print(f"MISSING {raw}")
            failed = True
            continue
        issues = check_file(path)
        if issues:
            failed = True
            print(f"FAIL {path}")
            for issue in issues:
                print(f"  {issue}")
        else:
            print(f"PASS {path}")
    return 1 if failed else 0


if __name__ == "__main__":
    sys.exit(main())

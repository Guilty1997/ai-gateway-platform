#!/usr/bin/env python3
"""许可证合规审计：解析 CycloneDX 聚合 SBOM，按白名单校验全部第三方依赖。

用法:
    python tools/license_audit.py [target/sbom.json] [--report target/third-party-licenses.md]

规则（详细设计 §12.4）:
  - 运行期/测试期白名单: Apache-2.0, MIT, MIT-0, BSD-2-Clause, BSD-3-Clause, ISC,
    EPL-1.0, EPL-2.0, EDL-1.0, Bouncy Castle License
  - 禁止: AGPL / GPL / LGPL / SSPL（作为多许可表达式中的一个可选项时允许，例如
    "EPL-2.0 OR LGPL-2.1-only" 选择 EPL-2.0 即合规）
  - 多许可选择按 OR 语义：任一可选项在白名单内即通过；SPDX 表达式支持 AND/OR/括号/WITH
  - 第一方构件（com.aigw）不参与校验
  - 缺少许可证信息的第三方构件视为违规

退出码: 0 全部合规；1 存在违规；2 输入错误。
"""

from __future__ import annotations

import json
import sys
from pathlib import Path

# 白名单（SPDX 标识符）
RUNTIME_WHITELIST = {
    "Apache-2.0",
    "MIT",
    "MIT-0",
    "BSD-2-Clause",
    "BSD-3-Clause",
    "ISC",
    "EPL-1.0",
    "EPL-2.0",
    "EDL-1.0",
    "Bouncy Castle License",
}

# 非 SPDX 标识（部分 POM 的 license name 字段）到规范化名称的映射
NAME_ALIASES = {
    "Apache License, Version 2.0": "Apache-2.0",
    "Apache License 2.0": "Apache-2.0",
    "The Apache License, Version 2.0": "Apache-2.0",
    "The Apache Software License, Version 2.0": "Apache-2.0",
    "MIT License": "MIT",
    "The MIT License": "MIT",
    "Bouncy Castle Licence": "Bouncy Castle License",
    "Bouncy Castle License": "Bouncy Castle License",
    "Eclipse Public License 2.0": "EPL-2.0",
    "Eclipse Public License - v 2.0": "EPL-2.0",
    "Eclipse Public License v2.0": "EPL-2.0",
    "Eclipse Public License 1.0": "EPL-1.0",
    "Eclipse Distribution License - v 1.0": "EDL-1.0",
    "BSD-2-Clause": "BSD-2-Clause",
    "BSD-3-Clause": "BSD-3-Clause",
}

FORBIDDEN_PREFIXES = ("AGPL", "GPL", "LGPL", "SSPL")


def canonical(token: str) -> str:
    token = token.strip()
    return NAME_ALIASES.get(token, token)


def is_forbidden(token: str) -> bool:
    t = token.upper()
    return any(t.startswith(p) for p in FORBIDDEN_PREFIXES)


class ExpressionParser:
    """SPDX 许可表达式求值：true 表示可按白名单选用。"""

    def __init__(self, expr: str, whitelist: set[str]):
        self.tokens = self._tokenize(expr)
        self.pos = 0
        self.whitelist = whitelist

    @staticmethod
    def _tokenize(expr: str) -> list[str]:
        spaced = expr.replace("(", " ( ").replace(")", " ) ")
        return spaced.split()

    def parse(self) -> bool:
        if not self.tokens:
            return False
        value = self._parse_or()
        if self.pos != len(self.tokens):
            raise ValueError("unexpected token: " + " ".join(self.tokens[self.pos:]))
        return value

    def _parse_or(self) -> bool:
        value = self._parse_and()
        while self.pos < len(self.tokens) and self.tokens[self.pos].upper() == "OR":
            self.pos += 1
            rhs = self._parse_and()
            value = value or rhs
        return value

    def _parse_and(self) -> bool:
        value = self._parse_atom()
        while self.pos < len(self.tokens) and self.tokens[self.pos].upper() == "AND":
            self.pos += 1
            rhs = self._parse_atom()
            value = value and rhs
        return value

    def _parse_atom(self) -> bool:
        if self.pos >= len(self.tokens):
            raise ValueError("unexpected end of expression")
        tok = self.tokens[self.pos]
        if tok == "(":
            self.pos += 1
            value = self._parse_or()
            if self.pos >= len(self.tokens) or self.tokens[self.pos] != ")":
                raise ValueError("missing closing parenthesis")
            self.pos += 1
            return value
        # license id, optionally followed by WITH <exception>
        self.pos += 1
        lic = canonical(tok)
        if self.pos < len(self.tokens) and self.tokens[self.pos].upper() == "WITH":
            self.pos += 2  # skip WITH + exception id
        return lic in self.whitelist


def entry_allowed(entry: dict, whitelist: set[str]) -> tuple[bool, str]:
    """判断单个 licenses 条目；返回 (是否允许, 可读标签)。"""
    if "expression" in entry:
        expr = entry["expression"]
        ok = ExpressionParser(expr, whitelist).parse()
        return ok, expr
    lic = entry.get("license", {})
    ident = lic.get("id")
    label = ident if ident else (lic.get("name") or "<unknown>")
    return canonical(label) in whitelist, label


def component_allowed(component: dict, whitelist: set[str]) -> tuple[bool, list[str]]:
    """CycloneDX 中多个 licenses 条目之间按 OR 语义处理。"""
    entries = component.get("licenses") or []
    labels: list[str] = []
    if not entries:
        return False, ["<missing>"]
    for entry in entries:
        ok, label = entry_allowed(entry, whitelist)
        labels.append(label)
        if ok:
            return True, labels
    return False, labels


def main(argv: list[str]) -> int:
    args = [a for a in argv[1:] if not a.startswith("--")]
    sbom_path = Path(args[0]) if args else Path("target/sbom.json")
    report_path = None
    for i, a in enumerate(argv[1:], start=1):
        if a == "--report" and i + 1 < len(argv):
            report_path = Path(argv[i + 1])

    if not sbom_path.is_file():
        print(f"[license-audit] SBOM not found: {sbom_path}", file=sys.stderr)
        return 2
    data = json.loads(sbom_path.read_text(encoding="utf-8"))
    components = data.get("components", [])

    violations: list[tuple[str, list[str]]] = []
    checked = 0
    third_party: list[dict] = []
    for c in components:
        group = c.get("group") or ""
        if group == "com.aigw":
            continue
        checked += 1
        third_party.append(c)
        ok, labels = component_allowed(c, RUNTIME_WHITELIST)
        if not ok:
            coord = f"{group}:{c.get('name')}:{c.get('version')}"
            violations.append((coord, labels))

    if report_path is not None:
        lines = [
            "# 第三方依赖许可证清单（由 tools/license_audit.py 从 SBOM 生成）",
            "",
            f"- SBOM: `{sbom_path.as_posix()}`",
            f"- 校验第三方构件数: {checked}",
            f"- 违规数: {len(violations)}",
            "",
            "| 构件 | 版本 | 许可证（SBOM 原始声明） |",
            "|---|---|---|",
        ]
        for c in sorted(third_party, key=lambda x: ((x.get("group") or ""), x.get("name") or "")):
            entries = c.get("licenses") or []
            labels = []
            for e in entries:
                if "expression" in e:
                    labels.append(e["expression"])
                else:
                    lic = e.get("license", {})
                    labels.append(lic.get("id") or lic.get("name") or "<unknown>")
            coord = (c.get("group") or "") + ":" + (c.get("name") or "")
            lines.append(f"| {coord} | {c.get('version') or ''} | {' OR '.join(labels) or '<missing>'} |")
        lines.append("")
        report_path.write_text("\n".join(lines), encoding="utf-8")
        print(f"[license-audit] report written: {report_path}")

    print(f"[license-audit] checked {checked} third-party components against whitelist {sorted(RUNTIME_WHITELIST)}")
    if violations:
        print(f"[license-audit] FAILED: {len(violations)} component(s) outside whitelist:")
        for coord, labels in sorted(violations):
            print(f"  - {coord}: {', '.join(labels)}")
        return 1
    print("[license-audit] PASSED")
    return 0


if __name__ == "__main__":
    try:
        sys.exit(main(sys.argv))
    except Exception as exc:  # noqa: BLE001
        print(f"[license-audit] error: {exc}", file=sys.stderr)
        sys.exit(2)

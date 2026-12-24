#!/usr/bin/env python3
# -*- coding: utf-8 -*-
"""
指令 B：热门候选提案脚本（只读，不写模板库、不改 hot_pack.json）

输入：ChineseBQB 的 catalog/search.json 索引（可用 --index 指定本地文件；
      没有时自动下载并缓存到 scripts/.cache/chinesebqb_search.json）
逻辑：按 --category 指定分类，或 --mode recent 取索引尾部作为「最近更新/新增」的近似；
      筛选 20–50 条静态候选，输出 scripts/candidate_hot.json。
输出每条：id、title、tags、sourceUrl，以及一句 why（为什么可能是热门）。
是否写入 hot_pack.json 由人工确认后手动合并，本脚本不做。
"""
from __future__ import annotations

import argparse
import collections
import json
import re
import sys
import urllib.request
from pathlib import Path

ROOT = Path(__file__).resolve().parent.parent
CACHE_DIR = Path(__file__).resolve().parent / ".cache"
SEARCH_URL = "https://zhaoolee.com/ChineseBQB/catalog/search.json"
UA = "Mozilla/5.0 (Windows NT 10.0; Win64; x64) AppleWebKit/537.36 Chrome/120 Safari/537.36"
HOT_PACK = ROOT / "app" / "src" / "main" / "assets" / "stickers" / "hot_pack.json"

# 与 import_templates.py 相同的语义标签表（保持候选标签和模板标签一致）
CATEGORY_TAGS = {
    "Panda金馆长熊猫": ["熊猫头", "斗图", "无语", "嘲讽", "搞笑"],
    "白色小人": ["白色小人", "沙雕", "搞笑", "无语"],
    "猫和老鼠": ["猫和老鼠", "汤姆", "杰瑞", "搞笑"],
    "是喵星人啦": ["猫", "喵星人", "可爱", "卖萌"],
    "沙雕企鹅": ["企鹅", "沙雕", "呆萌"],
    "滑稽大佬": ["滑稽", "搞笑", "阴险"],
    "小幺鸡": ["小幺鸡", "可爱", "搞笑"],
    "可爱的女孩纸": ["女孩", "可爱", "卖萌"],
    "程序员": ["程序员", "代码", "打工人", "加班"],
    "打电话": ["打电话", "喂", "联系"],
    "表情符号": ["表情", "emoji", "符号"],
}


def load_index(path: str | None) -> list[dict]:
    if path:
        p = Path(path)
        data = json.loads(p.read_text(encoding="utf-8"))
        return data if isinstance(data, list) else []
    CACHE_DIR.mkdir(parents=True, exist_ok=True)
    cache = CACHE_DIR / "chinesebqb_search.json"
    if cache.exists() and cache.stat().st_size > 1000:
        try:
            data = json.loads(cache.read_text(encoding="utf-8"))
            if isinstance(data, list) and data:
                return data
        except Exception:  # noqa: BLE001
            pass
    req = urllib.request.Request(SEARCH_URL, headers={"User-Agent": UA})
    with urllib.request.urlopen(req, timeout=90) as resp:
        raw = resp.read()
    cache.write_bytes(raw)
    data = json.loads(raw.decode("utf-8"))
    return data if isinstance(data, list) else []


def clean_title(t: str) -> str:
    return re.sub(r"[^\u4e00-\u9fffA-Za-z0-9]+", "", t or "")[:12] or "表情"


def tags_for(title: str) -> list[str]:
    for key, extra in CATEGORY_TAGS.items():
        if key in title or clean_title(title) == key or key.startswith(clean_title(title)):
            return list(dict.fromkeys([clean_title(title)] + extra))
    return [clean_title(title)]


def tidy_label(item: dict) -> str:
    lab = re.sub(r"[\s_]+", "", str(item.get("label") or item.get("name") or ""))
    lab = re.sub(r"^\d+", "", lab)
    lab = re.sub(r"\d{3,}$", "", lab)
    return lab[:12]


def main() -> int:
    ap = argparse.ArgumentParser(description="生成热门模板候选（不写 hot_pack.json）")
    ap.add_argument("--index", default=None, help="本地 ChineseBQB search.json 路径；缺省自动下载/读缓存")
    ap.add_argument("--category", action="append", help="限定分类（标题或子串），可重复；缺省按 recent 模式")
    ap.add_argument("--mode", choices=["recent", "category"], default="category")
    ap.add_argument("--count", type=int, default=30, help="候选数量 20–50")
    ap.add_argument("--out", default=str(Path(__file__).resolve().parent / "candidate_hot.json"))
    args = ap.parse_args()

    count = max(20, min(50, args.count))
    out_path = Path(args.out).resolve()
    if out_path == HOT_PACK.resolve():
        print("拒绝写入 hot_pack.json：脚本只生成候选，请人工确认后合并。", file=sys.stderr)
        return 2
    if out_path.exists() and out_path.name == "hot_pack.json":
        print("拒绝写入 hot_pack.json：脚本只生成候选，请人工确认后合并。", file=sys.stderr)
        return 2

    all_items = load_index(args.index)
    if not all_items:
        print("索引为空或无法读取", file=sys.stderr)
        return 1
    cats = collections.Counter(x.get("categoryTitle") for x in all_items)
    hot_ids: set[str] = set()
    if HOT_PACK.exists():
        try:
            hp = json.loads(HOT_PACK.read_text(encoding="utf-8"))
            hot_ids = {str(x.get("templateId", "")).replace("cqbq_", "") for x in hp.get("items", [])}
        except Exception:  # noqa: BLE001
            pass

    pool: list[tuple[dict, str]] = []
    if args.mode == "category" and args.category:
        for c in args.category:
            matched = [x for x in all_items if c in str(x.get("categoryTitle") or "")]
            for it in matched:
                if it.get("animated") or not str(it.get("name", "")).lower().endswith((".jpg", ".jpeg", ".png", ".webp")):
                    continue
                w, h = int(it.get("width") or 0), int(it.get("height") or 0)
                if w < 90 or h < 90 or w > 900 or h > 900:
                    continue
                cat = str(it.get("categoryTitle") or "")
                total = cats.get(cat, 0)
                why = (
                    f"来自高频分类「{clean_title(cat)}」（共 {total} 张），静态图 {w}x{h}、{int(it.get('bytes') or 0) // 1024}KB，"
                    f"画幅适合加字，可作「{'/'.join(tags_for(cat)[1:3])}」热门入口候选"
                )
                pool.append((it, why))
        # 分类间轮流取，避免全被第一个大分类占满
        by_cat: dict[str, list[tuple[dict, str]]] = collections.defaultdict(list)
        for it, why in pool:
            by_cat[it.get("categoryTitle")].append((it, why))
        picked: list[tuple[dict, str]] = []
        idx = 0
        while len(picked) < count:
            added = False
            for cat in by_cat:
                if idx < len(by_cat[cat]) and len(picked) < count:
                    picked.append(by_cat[cat][idx])
                    added = True
            if not added:
                break
            idx += 1
        pool = picked
    else:
        # recent：search.json 没有时间字段，用索引尾部（最新写入位置）近似「最近更新/新增」
        cand = list(reversed(all_items))[: count * 4]
        for it in cand:
            if it.get("animated") or not str(it.get("name", "")).lower().endswith((".jpg", ".jpeg", ".png")):
                continue
            w, h = int(it.get("width") or 0), int(it.get("height") or 0)
            if w < 90 or h < 90 or w > 900 or h > 900:
                continue
            cat = str(it.get("categoryTitle") or "")
            why = f"索引尾部条目（近似最近新增），来自「{clean_title(cat)}」，静态图 {w}x{h}，建议人工核对后再决定是否入热门"
            pool.append((it, why))
            if len(pool) >= count:
                break

    out = []
    seen: set[str] = set()
    for it, why in pool:
        if len(out) >= count:
            break
        iid = str(it.get("id") or "")
        if not iid or iid in seen or iid in hot_ids:
            continue
        seen.add(iid)
        cat = str(it.get("categoryTitle") or "")
        label = tidy_label(it)
        title = f"{clean_title(cat)}·{label}" if label else clean_title(cat)
        out.append({
            "id": f"cqbq_{iid}",
            "title": title,
            "tags": tags_for(cat),
            "sourceUrl": "https://zhaoolee.com/ChineseBQB/" + str(it.get("src") or ""),
            "why": why,
        })

    result = {
        "generatedBy": "scripts/propose_hot.py",
        "mode": "category" if (args.mode == "category" and args.category) else "recent",
        "note": "候选清单，仅供人工确认后合并到 hot_pack.json；脚本不会自动写入 hot_pack.json",
        "categories": args.category or [],
        "count": len(out),
        "candidates": out,
    }
    out_path.write_text(json.dumps(result, ensure_ascii=False, indent=2) + "\n", encoding="utf-8")
    print(f"生成候选 {len(out)} 条 → {out_path}")
    for c in out[:10]:
        print(f"  - {c['title']} | {c['why']}")
    if len(out) > 10:
        print(f"  ... 其余 {len(out) - 10} 条见文件")
    return 0


if __name__ == "__main__":
    sys.exit(main())

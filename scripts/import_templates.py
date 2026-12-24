#!/usr/bin/env python3
# -*- coding: utf-8 -*-
"""
指令 A：模板导入脚本（幂等，不修改已有模板）

数据源（按顺序尝试，失败则跳过并记录到失败清单）：
  1. ChineseBQB  https://zhaoolee.com/ChineseBQB/catalog/index.json  （按分类下载图片）
  2. meme.github.io  模板目录（接受 template ID 列表）
  3. Imgflip  https://api.imgflip.com/get_memes  （公开 API 热门前 100 模板）

输出：每张导入的图片生成 assets/templates/<id>.template.json 与 assets/templates/img/<id>.webp
  - 根据图片空白区域或下方额外加长长度计算文字槽位（不盖住关键面部区域）
  - 必须带 license 字段才会写入，否则视为失败跳过
  - 已存在的模板直接跳过（不覆盖、不改写）

用法：
  python scripts/import_templates.py --source chinesebqb \
      --category "Panda金馆长熊猫🐼:36" --category "白色小人👶🏻:32" ...
  python scripts/import_templates.py --source all --limit 20 --dry-run
"""
from __future__ import annotations

import argparse
import io
import json
import os
import re
import sys
import time
import urllib.parse
import urllib.request
from pathlib import Path

ROOT = Path(__file__).resolve().parent.parent
ASSETS_DIR = ROOT / "app" / "src" / "main" / "assets"
TEMPLATES_DIR = ASSETS_DIR / "templates"
IMG_DIR = TEMPLATES_DIR / "img"
CACHE_DIR = Path(__file__).resolve().parent / ".cache"
REPORT_PATH = Path(__file__).resolve().parent / "import_report.json"

CQBQ_BASE = "https://zhaoolee.com/ChineseBQB/"
CQBQ_INDEX = CQBQ_BASE + "catalog/index.json"
CQBQ_SEARCH = CQBQ_BASE + "catalog/search.json"
CQBQ_LICENSE = (
    "ChineseBQB open data (https://github.com/zhaoolee/ChineseBQB): README 声明表情包图片和标注数据完全开源；"
    "图片版权归原作者所有，仅作学习交流与个人非商业使用"
)
IMGFLIP_API = "https://api.imgflip.com/get_memes"
IMGFLIP_LICENSE = "Imgflip public API (https://imgflip.com/terms) — 模板来自公开接口，仅供个人非商业使用"
MEME_GH_CANDIDATES = [
    "https://meme.github.io/templates/index.json",
    "https://meme.github.io/templates.json",
]

ALL_STYLES = ["classic", "caption_bar", "center_bold", "neon", "top_bottom"]
UA = "Mozilla/5.0 (Windows NT 10.0; Win64; x64) AppleWebKit/537.36 (KHTML, like Gecko) Chrome/120 Safari/537.36"

# 高频语义分类 → 额外语义标签（让搜索能按情绪/场景命中）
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
    # ---- V3.8 批量扩充分类 ----
    "狗": ["狗", "修勾", "狗狗", "可爱"],
    "猪": ["猪", "小猪", "搞笑"],
    "小猪佩奇": ["小猪佩奇", "佩奇", "可爱"],
    "仓鼠": ["仓鼠", "可爱", "卖萌"],
    "熊本熊": ["熊本熊", "熊", "搞笑"],
    "开心鸭": ["开心鸭", "鸭子", "开心", "搞笑"],
    "假笑男孩": ["假笑男孩", "假笑", "尴尬", "微笑"],
    "可爱男孩纸": ["男孩", "可爱", "卖萌"],
    "苏大强": ["苏大强", "都挺好", "作爹", "搞笑"],
    "罗翔": ["罗翔", "张三", "普法", "段子"],
    "马保国": ["马保国", "闪电五连鞭", "搞笑", "鬼畜"],
    "奥特曼": ["奥特曼", "光之国", "打怪兽"],
    "柯南": ["柯南", "名侦探", "推理"],
    "海绵宝宝": ["海绵宝宝", "派大星", "搞笑"],
    "杰尼龟": ["杰尼龟", "宝可梦", "龟", "可爱"],
    "皮卡丘": ["皮卡丘", "宝可梦", "可爱"],
    "姚明": ["姚明", "表情包三巨头", "笑脸", "篮球"],
    "张学友": ["张学友", "表情包三巨头", "食屎啦"],
    "鲁迅": ["鲁迅", "没说过", "名言"],
    "胖虎": ["胖虎", "哆啦A梦", "搞笑"],
    "鹦鹉": ["鹦鹉", "鸟", "学舌"],
    "乌龟": ["乌龟", "龟", "慢"],
    "鸽子": ["鸽子", "咕咕咕", "放鸽子"],
    "斗图之王": ["斗图", "斗图之王", "表情包"],
    "全是心心": ["心心", "爱心", "喜欢", "表白"],
    "火柴人": ["火柴人", "小人", "搞怪"],
    "猫咪日常": ["猫", "猫咪", "日常", "可爱"],
    "哆啦A梦": ["哆啦A梦", "机器猫", "蓝胖子"],
    "黑神话悟空": ["黑神话悟空", "悟空", "猴子", "游戏"],
    "蔡徐坤": ["蔡徐坤", "鸡你太美", "篮球", "梗"],
    "甄嬛传": ["甄嬛传", "宫斗", "娘娘"],
    "同福客栈": ["同福客栈", "武林外传", "佟掌柜", "搞笑"],
    "旅行青蛙": ["旅行青蛙", "青蛙", "佛系"],
    "饮茶哥": ["饮茶哥", "饮茶", "搞笑"],
    "黑人抬棺": ["黑人抬棺", "抬棺", "专业团队"],
}

_IMG_EXT = (".jpg", ".jpeg", ".png", ".webp")


def log(msg: str) -> None:
    print(msg, flush=True)


def http_get(url: str, timeout: int = 20, retries: int = 2) -> bytes:
    last = None
    for i in range(retries + 1):
        try:
            req = urllib.request.Request(url, headers={"User-Agent": UA})
            with urllib.request.urlopen(req, timeout=timeout) as resp:
                return resp.read()
        except Exception as e:  # noqa: BLE001
            last = e
            if i < retries:
                time.sleep(1.0 + i)
    raise RuntimeError(f"请求失败 {url}: {last}")


def http_json(url: str, timeout: int = 25) -> object:
    return json.loads(http_get(url, timeout=timeout).decode("utf-8", errors="replace"))


def cached_json(url: str, cache_name: str) -> object:
    CACHE_DIR.mkdir(parents=True, exist_ok=True)
    p = CACHE_DIR / cache_name
    if p.exists() and p.stat().st_size > 100:
        try:
            return json.loads(p.read_text(encoding="utf-8"))
        except Exception:  # noqa: BLE001
            pass
    raw = http_get(url, timeout=60)
    data = json.loads(raw.decode("utf-8"))
    p.write_bytes(raw)
    return data


def clean_title(title: str) -> str:
    t = re.sub(r"[^\u4e00-\u9fffA-Za-z0-9]+", "", title or "")
    return t[:12] or "表情"


def tags_for(title: str) -> list[str]:
    """分类标签：第一个元素用作「分类名」（用于按分类浏览），后面是语义标签（用于搜索）。"""
    ct = clean_title(title)
    label, extra = ct, None
    if ct in CATEGORY_TAGS:
        extra = CATEGORY_TAGS[ct]
    else:
        for key, val in CATEGORY_TAGS.items():
            if key in title or key in ct or ct in key:
                label, extra = key, val
                break
    out = [label]
    if extra:
        out.extend(extra)
    return list(dict.fromkeys(out))


def clean_label(label: str, fallback_idx: int) -> str:
    lab = re.sub(r"[\s_]+", "", label or "")
    # 纯数字 / 纯编号没有语义，用序号代替
    if not lab or re.fullmatch(r"\d+", lab):
        return f"{fallback_idx:02d}"
    # 去掉末尾的编号
    lab = re.sub(r"\d{3,}$", "", lab)
    return lab[:10] or f"{fallback_idx:02d}"


# ---------------- 图片版式分析 ----------------

def _load_pil():
    try:
        from PIL import Image  # type: ignore
        return Image
    except Exception as e:  # noqa: BLE001
        raise RuntimeError("需要 Pillow 才能分析图片，请用带 Pillow 的 Python 运行（如 F:/work/ai_space/sd-local/.venv/Scripts/python.exe）") from e


def analyze_blank_bands(img) -> tuple[float, float]:
    """返回 (顶部空白带占比, 底部空白带占比)。空白带 = 连续接近纯色（亮或暗）的行。"""
    w, h = img.size
    rgb = img.convert("RGB")
    px = rgb.load()
    step_x = max(1, w // 48)

    def row_blank(y: int) -> bool:
        vals = []
        for x in range(0, w, step_x):
            r, g, b = px[x, y]
            vals.append((r + g + b) / 3.0)
        mean = sum(vals) / len(vals)
        return (max(vals) - min(vals)) <= 20 and (mean >= 205 or mean <= 45)

    def run(start: int, step: int) -> int:
        n = 0
        y = start
        while 0 <= y < h and row_blank(y):
            n += 1
            y += step
        return n

    top = run(0, 1)
    bottom = run(h - 1, -1)
    return top / h, bottom / h


def build_layout(img, w: int, h: int) -> tuple[dict, list[dict]]:
    """
    根据空白区域决定槽位；没有可用空白就在下方加长 26% 作为字幕区。
    返回 (canvas_json, slots_json)
    """
    top_f, bot_f = analyze_blank_bands(img)
    band_min, band_max = 0.14, 0.36
    top_ok = band_min <= top_f <= band_max
    bot_ok = band_min <= bot_f <= band_max

    if top_ok and bot_ok:
        canvas = {"extendTop": 0, "extendBottom": 0, "fill": "#FFFFFF"}
        slots = [
            {"id": "top", "type": "text", "rect": [0.04, 0.012, 0.96, round(top_f - 0.012, 4)],
             "maxChars": 18, "defaultStyle": "top_bottom", "maxLines": 1, "zIndex": 1},
            {"id": "bottom", "type": "text", "rect": [0.04, round(1 - bot_f + 0.012, 4), 0.96, 0.988],
             "maxChars": 18, "defaultStyle": "top_bottom", "maxLines": 1, "zIndex": 2},
        ]
        return canvas, slots
    if top_ok:
        canvas = {"extendTop": 0, "extendBottom": 0, "fill": "#FFFFFF"}
        slots = [{"id": "caption", "type": "text", "rect": [0.04, 0.012, 0.96, round(top_f - 0.012, 4)],
                  "maxChars": 28, "defaultStyle": "classic", "maxLines": 2, "zIndex": 1}]
        return canvas, slots
    if bot_ok:
        canvas = {"extendTop": 0, "extendBottom": 0, "fill": "#FFFFFF"}
        slots = [{"id": "caption", "type": "text", "rect": [0.04, round(1 - bot_f + 0.012, 4), 0.96, 0.988],
                  "maxChars": 28, "defaultStyle": "classic", "maxLines": 2, "zIndex": 1}]
        return canvas, slots

    # 没有空白：下方额外加长 26% 放字幕（白底字幕条）
    ext = 0.26
    final_h = h * (1 + ext)
    top = (h + 0.030 * h) / final_h
    bottom = (h + 0.230 * h) / final_h
    canvas = {"extendTop": 0, "extendBottom": ext, "fill": "#FFFFFF"}
    slots = [{"id": "caption", "type": "text", "rect": [0.04, round(top, 4), 0.96, round(bottom, 4)],
              "maxChars": 34, "defaultStyle": "caption_bar", "maxLines": 2, "zIndex": 1}]
    return canvas, slots


# ---------------- 数据源 ----------------

class SourceResult:
    def __init__(self, name: str):
        self.name = name
        self.templates: list[dict] = []
        self.image_bytes: dict[str, bytes] = {}
        self.failures: list[dict] = []


def resolve_category(cats: list[dict], wanted: str) -> dict | None:
    """按 slug / title / number / folder 子串匹配分类"""
    w = wanted.strip()
    for c in cats:
        if w in (c.get("slug"), c.get("title"), c.get("number"), c.get("folder")):
            return c
    for c in cats:
        if w and (w in (c.get("title") or "") or w in (c.get("folder") or "") or w == c.get("number")):
            return c
    return None


def source_chinesebqb(plan: list[tuple[str | None, int | None]], dry_run: bool, res: SourceResult) -> None:
    index = cached_json(CQBQ_INDEX, "chinesebqb_index.json")
    cats = index.get("categories", []) if isinstance(index, dict) else []
    if not cats:
        res.failures.append({"source": "chinesebqb", "id": "-", "reason": "catalog/index.json 无分类数据"})
        return
    search_items: list[dict] | None = None
    seen_ids: set[str] = set()

    for wanted, limit in plan:
        if not wanted:
            res.failures.append({"source": "chinesebqb", "id": "-", "reason": "缺少 --category 参数"})
            continue
        c = resolve_category(cats, wanted)
        if c is None:
            res.failures.append({"source": "chinesebqb", "id": wanted, "reason": "分类不存在"})
            continue
        items: list[dict] = []
        try:
            arr = cached_json(f"{CQBQ_BASE}catalog/{c['slug']}.json", f"cat_{c['slug']}.json")
            if isinstance(arr, list):
                items = arr
        except Exception as e:  # noqa: BLE001
            log(f"[chinesebqb] 分类接口失败，改用 search.json：{e}")
        if not items:
            if search_items is None:
                raw = cached_json(CQBQ_SEARCH, "chinesebqb_search.json")
                search_items = raw if isinstance(raw, list) else []
            items = [x for x in search_items if x.get("categoryTitle") == c.get("title")]

        title = c.get("title") or "表情"
        tags = tags_for(title)
        ct = clean_title(title)
        count = 0
        for it in items:
            if limit is not None and count >= limit:
                break
            iid = str(it.get("id") or "")
            name = str(it.get("name") or "")
            if not iid or iid in seen_ids:
                continue
            if it.get("animated") or name.lower().endswith(".gif"):
                continue
            w = int(it.get("width") or 0)
            h = int(it.get("height") or 0)
            if w < 90 or h < 90 or w > 900 or h > 900:
                continue
            tid = f"cqbq_{iid}"
            tpl_path = TEMPLATES_DIR / f"{tid}.template.json"
            if tpl_path.exists():
                seen_ids.add(iid)
                count += 1  # 已存在也占名额，保证重复运行选出的集合一致
                continue
            if dry_run:
                seen_ids.add(iid)
                count += 1
                res.templates.append({"id": tid, "dry": True})
                continue
            # 下载缩略图（webp 体积小），失败回退原图
            raw = None
            used = ""
            for rel in (it.get("thumb"), it.get("src")):
                if not rel:
                    continue
                try:
                    raw = http_get(CQBQ_BASE + rel, timeout=8, retries=0)
                    used = CQBQ_BASE + rel
                    break
                except Exception as e:  # noqa: BLE001
                    res.failures.append({"source": "chinesebqb", "id": tid, "reason": f"图片下载失败 {rel}: {e}"})
            if raw is None:
                continue
            try:
                Image = _load_pil()
                im = Image.open(io.BytesIO(raw))
                iw, ih = im.size
                if iw < 90 or ih < 90:
                    res.failures.append({"source": "chinesebqb", "id": tid, "reason": f"图片过小 {iw}x{ih}"})
                    continue
                # 仅保留静态图（动图 webp 有多帧）
                if getattr(im, "n_frames", 1) > 1:
                    continue
                canvas, slots = build_layout(im, iw, ih)
            except Exception as e:  # noqa: BLE001
                res.failures.append({"source": "chinesebqb", "id": tid, "reason": f"图片解析失败: {e}"})
                continue
            label = clean_label(str(it.get("label") or ""), count + 1)
            tpl = {
                "id": tid,
                "name": f"{ct}·{label}"[:20],
                "baseImage": f"templates/img/{tid}.webp",
                "slots": slots,
                "tags": tags,
                "source": "chinesebqb",
                "sourceItemId": iid,
                "sourceUrl": CQBQ_BASE + str(it.get("src") or ""),
                "license": CQBQ_LICENSE,
                "canvas": canvas,
            }
            res.templates.append(tpl)
            res.image_bytes[tid] = raw
            seen_ids.add(iid)
            count += 1
            if len(res.templates) % 20 == 0:
                log(f"[chinesebqb] 已准备 {len(res.templates)} 套模板（当前分类 {ct}）")
        log(f"[chinesebqb] 分类 {ct} 完成（已收集 {len(res.templates)} 套）")


def source_meme_github(ids: list[str] | None, dry_run: bool, res: SourceResult) -> None:
    """meme.github.io 模板目录：当前环境 404 / 不可达时记录失败并跳过。"""
    last_err = ""
    for url in MEME_GH_CANDIDATES:
        try:
            data = http_json(url, timeout=8)
            log(f"[meme.github.io] 可用：{url}")
            # 该源没有稳定的字段约定；能读到目录也不在本 MVP 强行猜测结构
            items = data if isinstance(data, list) else (data.get("templates") if isinstance(data, dict) else None)
            if not isinstance(items, list) or not items:
                res.failures.append({"source": "meme.github.io", "id": "-", "reason": "模板目录结构未知，跳过"})
                return
            # 该源没有稳定的模板目录字段约定（当前仅探测到不可用），不在 MVP 猜结构导入
            res.failures.append({"source": "meme.github.io", "id": "-", "reason": "模板 ID 列表格式未约定，跳过"})
            return
        except Exception as e:  # noqa: BLE001
            last_err = str(e)
    res.failures.append({"source": "meme.github.io", "id": (",".join(ids) if ids else "-"), "reason": f"模板目录不可达: {last_err}"})


def source_imgflip(limit: int | None, dry_run: bool, res: SourceResult) -> None:
    try:
        data = http_json(IMGFLIP_API, timeout=10)
    except Exception as e:  # noqa: BLE001
        res.failures.append({"source": "imgflip", "id": "-", "reason": f"API 不可达: {e}"})
        return
    memes = (data.get("data") or {}).get("memes") if isinstance(data, dict) else None
    if not isinstance(memes, list):
        res.failures.append({"source": "imgflip", "id": "-", "reason": "API 返回结构异常"})
        return
    for m in memes[: min(len(memes), limit or 100)]:
        mid = str(m.get("id") or "")
        url = str(m.get("url") or "")
        if not mid or not url:
            continue
        tid = f"imgflip_{mid}"
        if (TEMPLATES_DIR / f"{tid}.template.json").exists():
            continue
        if dry_run:
            res.templates.append({"id": tid, "dry": True})
            continue
        try:
            raw = http_get(url, timeout=20, retries=1)
            Image = _load_pil()
            im = Image.open(io.BytesIO(raw))
            iw, ih = im.size
            canvas, slots = build_layout(im, iw, ih)
            # Imgflip 模板是留白图（没有文字），槽位按通用上下区处理
            slots = [
                {"id": "top", "type": "text", "rect": [0.06, 0.03, 0.94, 0.22], "maxChars": 30,
                 "defaultStyle": "top_bottom", "maxLines": 2, "zIndex": 1},
                {"id": "bottom", "type": "text", "rect": [0.06, 0.76, 0.94, 0.97], "maxChars": 30,
                 "defaultStyle": "top_bottom", "maxLines": 2, "zIndex": 2},
            ]
            canvas = {"extendTop": 0, "extendBottom": 0, "fill": "#FFFFFF"}
            tpl = {
                "id": tid,
                "name": str(m.get("name") or tid)[:20],
                "baseImage": f"templates/img/{tid}.webp",
                "slots": slots,
                "tags": ["imgflip", "英文模板"],
                "source": "imgflip",
                "sourceItemId": mid,
                "sourceUrl": url,
                "license": IMGFLIP_LICENSE,
                "canvas": canvas,
            }
            res.templates.append(tpl)
            res.image_bytes[tid] = raw
        except Exception as e:  # noqa: BLE001
            res.failures.append({"source": "imgflip", "id": tid, "reason": str(e)})


# ---------------- 主流程 ----------------

def parse_category_plan(args) -> list[tuple[str | None, int | None]]:
    plan: list[tuple[str | None, int | None]] = []
    for c in args.category or []:
        limit = args.limit
        name = c
        m = re.match(r"^(.*?):(\d+)$", c)
        if m:
            name, limit = m.group(1), int(m.group(2))
        plan.append((name.strip(), limit))
    if not plan:
        plan = [(None, args.limit)]
    return plan


def main() -> int:
    ap = argparse.ArgumentParser(description="表情模板导入（指令 A）")
    ap.add_argument("--source", default="all", choices=["all", "chinesebqb", "meme.github.io", "imgflip"])
    ap.add_argument("--category", action="append", help="分类名 / slug / number，可写 名称:数量；可重复")
    ap.add_argument("--template-ids", default="", help="meme.github.io 的 template ID 列表（逗号分隔）")
    ap.add_argument("--limit", type=int, default=None, help="每个分类最多导入数量")
    ap.add_argument("--dry-run", action="store_true")
    ap.add_argument("--no-other-sources", action="store_true", help="只跑 chinesebqb，不试其它两个源")
    args = ap.parse_args()

    TEMPLATES_DIR.mkdir(parents=True, exist_ok=True)
    IMG_DIR.mkdir(parents=True, exist_ok=True)

    results: list[SourceResult] = []
    plan = parse_category_plan(args)

    if args.source in ("all", "chinesebqb"):
        r = SourceResult("chinesebqb")
        try:
            source_chinesebqb(plan, args.dry_run, r)
        except Exception as e:  # noqa: BLE001
            r.failures.append({"source": "chinesebqb", "id": "-", "reason": str(e)})
        results.append(r)

    if args.source in ("all", "meme.github.io") and not args.no_other_sources:
        r = SourceResult("meme.github.io")
        ids = [x.strip() for x in args.template_ids.split(",") if x.strip()]
        source_meme_github(ids, args.dry_run, r)
        results.append(r)

    if args.source in ("all", "imgflip") and not args.no_other_sources:
        r = SourceResult("imgflip")
        source_imgflip(args.limit, args.dry_run, r)
        results.append(r)

    imported = 0
    written_templates: list[str] = []
    failures: list[dict] = []
    for r in results:
        failures.extend(r.failures)
        for tpl in r.templates:
            if tpl.get("dry"):
                continue
            tid = tpl["id"]
            raw = r.image_bytes.get(tid)
            if not raw:
                failures.append({"source": r.name, "id": tid, "reason": "缺少图片数据"})
                continue
            # 没有 license 不静默导入
            if not str(tpl.get("license") or "").strip():
                failures.append({"source": r.name, "id": tid, "reason": "缺少 license 字段，拒绝导入"})
                continue
            tpl_path = TEMPLATES_DIR / f"{tid}.template.json"
            if tpl_path.exists():
                continue
            img_path = IMG_DIR / f"{tid}.webp"
            img_path.write_bytes(raw)
            tpl_path.write_text(json.dumps(tpl, ensure_ascii=False, indent=2) + "\n", encoding="utf-8")
            written_templates.append(tid)
            imported += 1

    by_source: dict[str, int] = {}
    for tid in written_templates:
        s = "unknown"
        for r in results:
            if any(t.get("id") == tid and not t.get("dry") for t in r.templates):
                s = r.name
                break
        by_source[s] = by_source.get(s, 0) + 1

    report = {
        "imported": imported,
        "dryRun": bool(args.dry_run),
        "bySource": by_source,
        "written": written_templates,
        "failures": failures,
    }
    REPORT_PATH.write_text(json.dumps(report, ensure_ascii=False, indent=2) + "\n", encoding="utf-8")

    log("")
    log(f"导入完成：新增 {imported} 套模板（{by_source}）" + ("（dry-run，未写盘）" if args.dry_run else ""))
    if failures:
        log(f"失败 / 跳过清单（{len(failures)} 条）：")
        for f in failures[:20]:
            log(f"  - [{f['source']}] {f['id']}: {f['reason']}")
        if len(failures) > 20:
            log(f"  ... 其余 {len(failures) - 20} 条见 {REPORT_PATH}")
    return 0


if __name__ == "__main__":
    sys.exit(main())

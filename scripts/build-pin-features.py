#!/usr/bin/env python3
"""把 pin 素材压成 app/src/main/assets/pins/features.bin —— 截图识别用的模板特征。

为什么不直接打包 PNG：
  识别只需要灰度结构 + 一层很粗的颜色，不需要原图和 4 倍分辨率。预先把每张图
  归一化、降采样成 16x16 + 32x32 灰度 + alpha 掩膜 + 8x8 颜色，109 个英雄
  合计约 175KB，比原图小一个数量级，运行时也不用解码上百张图。

为什么 v2 要加颜色（8x8 RGB）：
  灰度 NCC 是先减均值再算相关的，对亮度、对比度完全免疫，所以「深蓝兜帽 +
  浅色脸」和「黄脸 + 白兜帽」在灰度里都退化成一个亮斑，互相拿 0.7 以上的高分。
  实测黑鸦对什么都能拿 0.75，而正确英雄只有 0.6。加一层粗颜色（按格子扣掉
  亮度后比较色度）就能把这几个案子直接分开。

归一化口径（必须和 BanRecognizer.sampleGray 的采样口径一致）：
  1. 按 alpha > 30 取外接框裁紧 —— 各英雄画布尺寸差别很大（78x97 ~ 400x400），
     按画布缩放会让角色的视觉大小差好几倍；
  2. 等比缩放到最长边 56，居中贴进 64x64 透明画布（四周留 4px 余量）；
  3. 64x64 → 32x32 / 16x16 用 BOX（面积平均），和运行时的采样方式对齐。

v3 的颜色用「调色板占比」而不是逐格色度：
  逐格比色度时，黑色/深蓝这类暗部的色度本身就接近 0，于是「一片黑」和「一片黄」
  也能拿到 0.70——全库最黑的 CROW 反而成了百搭模板。改成把每个像素归到 9 个
  色桶（黑/灰/白/红/黄/绿/蓝/紫/粉）里数占比，再比分布，暗部就有自己的桶。
  桶的判定函数必须和 BanRecognizer.paletteBin 完全一致。

二进制格式（小端）：
  header 12 字节：'BPF1' | u16 version | u16 count | u8 coarse | u8 fine | u16 reserved
  v4 每条 4493 字节：
    u32 id | 16*16 灰度 | 32*32 灰度 | 32*32 alpha 位图(128B) | 9 桶颜色占比 | 32*32 RGB(3072B)

  为什么要有 32*32 的原始 RGB：
    灰度 NCC 先减均值，对亮度/对比度免疫，于是「深蓝兜帽 + 浅脸」和「黄脸 + 白兜帽」
    在灰度里都退化成亮斑，互相拿 0.7 以上。实测同一张游戏内图标，手工框准后
    灰度只能给正确英雄 0.484，而逐像素比 RGB 能到 0.811 且排第一。
    所以搜索阶段就要用 RGB 打分，不能只在最后补一刀。

用法：
  python scripts/build-pin-features.py [--pins 素材目录]   # ban 位用的 pin 模板
  python scripts/build-pin-features.py --portraits          # pick 位模板（当前用英雄头像占位）

为什么要第二套：ban 位显示的是 pin 表情，pick 位（蓝栏里玩家选完的英雄、红格里的敌方）
显示的是英雄头像，两套画风不同，模板不能混用。识别时两套都算，取分高的那个，
省得再去猜游戏用哪张图。
"""
from __future__ import annotations

import json
import struct
import sys
from pathlib import Path

from PIL import Image

ROOT = Path(__file__).resolve().parent.parent
PINS = ROOT / ".tmp" / "pins"
FANKIT = ROOT / "scripts" / "pin-sources" / "fankit"
META = ROOT / "app" / "src" / "main" / "assets" / "data" / "brawl_meta.json"
OUT = ROOT / "app" / "src" / "main" / "assets" / "pins" / "features.bin"

COARSE = 16
FINE = 32
CANVAS = 64
INNER = 56
ALPHA_CUT = 140
VERSION = 4
PALETTE = 9

# Fan Kit 高清版覆盖：CDN 上这几个新英雄的 pin 只有 78~120px，糊到没法当模板。
FANKIT_FILES = {
    "emoji_nori.png": "NORI",
    "emoji_wendy.png": "WENDY",
    "emoji_cosmo.png": "COSMO",
    "emoji_vince.png": "VINCE",
    "emoji_thunderfrog.png": "THUNDER FROGS",
}


def normalize(path: Path) -> Image.Image:
    """按 alpha 外接框裁紧 → 等比缩放 → 居中贴进 64x64。"""
    im = Image.open(path).convert("RGBA")
    bbox = im.split()[-1].point(lambda v: 255 if v > 30 else 0).getbbox()
    if bbox:
        im = im.crop(bbox)
    w, h = im.size
    k = INNER / max(w, h)
    im = im.resize((max(1, round(w * k)), max(1, round(h * k))), Image.LANCZOS)
    canvas = Image.new("RGBA", (CANVAS, CANVAS), (0, 0, 0, 0))
    canvas.paste(im, ((CANVAS - im.width) // 2, (CANVAS - im.height) // 2), im)
    return canvas


def features(path: Path) -> tuple[bytes, bytes, bytes, bytes, bytes]:
    canvas = normalize(path)
    fine = canvas.resize((FINE, FINE), Image.LANCZOS)
    coarse = canvas.resize((COARSE, COARSE), Image.LANCZOS)

    def gray(img: Image.Image) -> bytes:
        px = list(img.convert("RGB").getdata())
        return bytes(round(0.299 * r + 0.587 * g + 0.114 * b) for r, g, b in px)

    alpha = fine.split()[-1]
    bits = bytearray((FINE * FINE) // 8)
    for i, a in enumerate(alpha.getdata()):
        if a > ALPHA_CUT:
            bits[i >> 3] |= 1 << (i & 7)

    # 9 桶颜色占比：在归一化画布上按 alpha 取像素，桶函数和运行时一致
    hist = [0] * PALETTE
    total = 0
    for r, g, b, a in canvas.getdata():
        if a <= ALPHA_CUT:
            continue
        hist[palette_bin(r, g, b)] += 1
        total += 1
    if total == 0:
        hist[0] = 1
        total = 1
    color_bytes = bytes(min(255, round(h * 255 / total)) for h in hist)

    # 32*32 的 RGB，透明区补 0（由 alpha 掩膜排除）
    rgb32 = canvas.convert("RGBA").resize((FINE, FINE), Image.LANCZOS)
    rgb_bytes = bytearray()
    for r, g, b, a in rgb32.getdata():
        k = a / 255.0
        rgb_bytes += bytes((round(r * k), round(g * k), round(b * k)))
    return gray(coarse), gray(fine), bytes(bits), color_bytes, bytes(rgb_bytes)


def palette_bin(r: int, g: int, b: int) -> int:
    """黑 / 灰 / 白 / 红 / 黄 / 绿 / 蓝 / 紫 / 粉 —— 必须和 Kotlin 端逐字一致"""
    mx = max(r, g, b)
    mn = min(r, g, b)
    v = mx / 255.0
    if v < 0.20:
        return 0
    s = 0.0 if mx == 0 else (mx - mn) / mx
    if s < 0.22:
        return 2 if v > 0.75 else 1
    d = mx - mn
    if mx == r:
        h = (60.0 * ((g - b) / d) + 360.0) % 360.0
    elif mx == g:
        h = 60.0 * ((b - r) / d) + 120.0
    else:
        h = 60.0 * ((r - g) / d) + 240.0
    if h < 20 or h >= 340:
        return 3
    if h < 65:
        return 4
    if h < 160:
        return 5
    if h < 250:
        return 6
    if h < 290:
        return 7
    return 8


def main() -> None:
    global PINS, OUT
    argv = sys.argv[1:]
    if "--portraits" in argv:
        # pick 位：直接吃 app 里已有的英雄头像（170×170），不用另外下素材
        PINS = ROOT / "app" / "src" / "main" / "assets" / "brawlers"
        OUT = ROOT / "app" / "src" / "main" / "assets" / "pins" / "pick-features.bin"
    elif "--pins" in argv:
        PINS = Path(argv[argv.index("--pins") + 1])
    meta = json.loads(META.read_text(encoding="utf-8"))
    by_name = {b["name"]: b["id"] for b in meta["brawlers"]}

    sources: dict[int, Path] = {}
    for bid in sorted(by_name.values()):
        p = PINS / f"{bid}.png"
        if p.exists():
            sources[bid] = p

    # 只有源图本身够糊（CDN 那批 78~120px）才用 Fan Kit 高清版覆盖；
    # 素材已经是 300px 以上时再覆盖反而会混进另一套画风。
    overridden: list[str] = []
    for fn, hero in ({} if "--portraits" in argv else FANKIT_FILES).items():
        p = FANKIT / fn
        bid = by_name.get(hero)
        if not (p.exists() and bid is not None):
            continue
        cur = sources[bid]
        if max(Image.open(cur).size) < 200:
            sources[bid] = p
            overridden.append(hero)

    missing = [b["name"] for b in meta["brawlers"] if b["id"] not in sources]
    if missing:
        raise SystemExit(f"缺少 pin 贴图：{', '.join(missing)}\n先跑 node scripts/fetch-pins.mjs")

    ids = sorted(sources)
    out = bytearray()
    out += b"BPF1"
    out += struct.pack("<HHBBH", VERSION, len(ids), COARSE, FINE, 0)
    for bid in ids:
        coarse, fine, bits, color, rgb32 = features(sources[bid])
        out += struct.pack("<I", bid)
        out += coarse
        out += fine
        out += bits
        out += color
        out += rgb32

    OUT.parent.mkdir(parents=True, exist_ok=True)
    OUT.write_bytes(bytes(out))
    print(f"特征已生成：{OUT.relative_to(ROOT)}")
    print(f"  英雄 {len(ids)} · 体积 {len(out) / 1024:.0f}KB · 每条 {len(out) // len(ids)} 字节")
    if overridden:
        print(f"  Fan Kit 覆盖 {len(overridden)} 个：{', '.join(overridden)}")


if __name__ == "__main__":
    main()

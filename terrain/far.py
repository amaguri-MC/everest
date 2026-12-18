#!/usr/bin/env python3
"""遠景用の広域地形データ far.bin を作る（Copernicus GLO-30 の4タイル -> EPSG:32645 の 30m グリッド）。
形式は CONTRACT の「遠景」。原点・軸は build.py と同じ（BC=(0,0)、X=東、Z=南）。"""
import gzip
import math
import struct
import sys
from pathlib import Path

import numpy as np

sys.path.insert(0, str(Path(__file__).resolve().parent))
import build  # noqa: E402

CELL = 30.0
NODATA = -32768
FAR_BBOX = {"lat_min": 27.80, "lat_max": 28.20, "lon_min": 86.70, "lon_max": 87.15}
FAR_TILES = ["N27_00_E086_00", "N27_00_E087_00", "N28_00_E086_00", "N28_00_E087_00"]


def far_utm_bounds(bbox=FAR_BBOX, zone=45, res=CELL):
    """範囲の4辺をたどった UTM 外接矩形(res の倍数に丸める)。"""
    t = np.linspace(0, 1, 101)
    lat = np.concatenate([bbox["lat_min"] + t * (bbox["lat_max"] - bbox["lat_min"])] * 2
                         + [np.full(101, bbox["lat_min"]), np.full(101, bbox["lat_max"])])
    lon = np.concatenate([np.full(101, bbox["lon_min"]), np.full(101, bbox["lon_max"])]
                         + [bbox["lon_min"] + t * (bbox["lon_max"] - bbox["lon_min"])] * 2)
    e, n = build.latlon_to_utm(lat, lon, zone)
    return (math.floor(e.min() / res) * res, math.floor(n.min() / res) * res,
            math.ceil(e.max() / res) * res, math.ceil(n.max() / res) * res)


def fetch_far(cfg):
    """COG 4タイルを結合して範囲(+余白)で切り出す(CI のみ)。"""
    import rasterio
    from rasterio.merge import merge

    b, m = FAR_BBOX, 0.02
    bounds = (b["lon_min"] - m, b["lat_min"] - m, b["lon_max"] + m, b["lat_max"] + m)
    with rasterio.Env(GDAL_DISABLE_READDIR_ON_OPEN="EMPTY_DIR",
                      CPL_VSIL_CURL_ALLOWED_EXTENSIONS=".tif"):
        srcs = [rasterio.open(cfg["dem_url"].format(tile=t)) for t in FAR_TILES]
        try:
            arr, transform = merge(srcs, bounds=bounds, nodata=np.nan, dtype="float32")
        finally:
            for s in srcs:
                s.close()
    return arr[0], transform


def reproject_far(arr, transform):
    """WGS84 -> EPSG:32645 の 30m グリッド(双一次)。データ外は NaN のまま。"""
    from rasterio.transform import from_origin
    from rasterio.warp import Resampling, reproject

    emin, nmin, emax, nmax = far_utm_bounds()
    w, h = int((emax - emin) / CELL), int((nmax - nmin) / CELL)
    dst = np.full((h, w), np.nan, dtype="float32")
    reproject(arr, dst, src_transform=transform, src_crs="EPSG:4326",
              dst_transform=from_origin(emin, nmax, CELL, CELL), dst_crs="EPSG:32645",
              resampling=Resampling.bilinear, src_nodata=np.nan, dst_nodata=np.nan)
    return build.Grid(dst.astype("float64"), CELL, float(emin), float(nmax))


def make_far(grid, pts, cfg, e0, n0):
    """grid(NaN=データなし, 原点未設定可)・pts(最後が山頂)・原点 UTM(e0,n0) から
    (標高 int16, 分類 uint8, x0, z0) を作る。山頂補正と分類は build.py と同じ。"""
    grid.e0, grid.n0 = float(e0), float(n0)
    nod = ~np.isfinite(grid.elev)
    if nod.all():
        raise ValueError("far: データがない")
    grid.elev = np.where(nod, np.nanmin(grid.elev), grid.elev)
    lift = build.correct_summit(grid, pts)
    cls = build.classify(grid.elev, build.slope_deg(grid), cfg["classify"])
    elev = np.rint(grid.elev).astype(np.int64)
    if elev.max() > 32767 or elev.min() < -32767:
        raise ValueError("far: 標高が int16 を超える")
    elev = np.where(nod, NODATA, elev).astype(np.int16)
    cls = np.where(nod, 255, cls).astype(np.uint8)
    x0 = (grid.emin - grid.e0) + 0.5 * grid.res
    z0 = (grid.n0 - grid.nmax) + 0.5 * grid.res
    return elev, cls, x0, z0, lift


def encode_far(elev, cls, x0, z0, cell=CELL):
    h, w = elev.shape
    raw = (struct.pack("<iifff", w, h, x0, z0, cell)
           + np.ascontiguousarray(elev, "<i2").tobytes() + np.ascontiguousarray(cls, np.uint8).tobytes())
    return gzip.compress(raw, 9, mtime=0)


def read_far(path):
    """far.bin を読み戻す。戻り: (elev[h,w] int16, cls[h,w] uint8, x0, z0, cell)。"""
    raw = gzip.decompress(Path(path).read_bytes())
    w, h, x0, z0, cell = struct.unpack("<iifff", raw[:20])
    n = w * h
    if len(raw) != 20 + 3 * n:
        raise ValueError(f"far.bin のサイズが合わない: {len(raw)} != {20 + 3 * n}")
    elev = np.frombuffer(raw, "<i2", n, 20).reshape(h, w)
    cls = np.frombuffer(raw, np.uint8, n, 20 + 2 * n).reshape(h, w)
    return elev, cls, x0, z0, cell


def run(cfg, pts, e0, n0, outdir, near_summit=None, arr_tr=None):
    """CI 本番: 取得 -> 再投影 -> far.bin。戻り: stats.md 用の行。"""
    arr, tr = arr_tr or fetch_far(cfg)
    grid = reproject_far(arr, tr)
    return write_far(grid, pts, cfg, e0, n0, outdir, near_summit)


def write_far(grid, pts, cfg, e0, n0, outdir, near_summit=None):
    elev, cls, x0, z0, lift = make_far(grid, pts, cfg, e0, n0)
    outdir = Path(outdir)
    outdir.mkdir(parents=True, exist_ok=True)
    data = encode_far(elev, cls, x0, z0)
    (outdir / "far.bin").write_bytes(data)
    h, w = elev.shape
    k = int(np.argmax(elev))
    i, j = divmod(k, w)
    sx, sz = x0 + j * CELL, z0 + i * CELL
    lines = [f"- 遠景 far.bin: {w}×{h} セル（{CELL:.0f} m）/ {len(data) / 1e6:.1f} MB / 山頂補正 +{lift:.1f} m",
             f"- 遠景の原点(BC) UTM: E {e0:.1f} / N {n0:.1f}（BC は (0,0)、X=東、Z=南）",
             f"- 遠景の最高点: 標高 {int(elev[i, j])} m / x {sx:.0f}, z {sz:.0f}"
             f"（セル(0,0)の中心 x {x0:.0f}, z {z0:.0f}）"]
    if near_summit is not None:
        d = math.hypot(sx - near_summit[0], sz - near_summit[1])
        lines.append(f"- 近景の山頂との差: {d:.0f} m（近景 x {near_summit[0]:.0f}, z {near_summit[1]:.0f}）")
        if d > 100 or int(elev[i, j]) != round(pts[-1]["elev"]):
            print(f"FAIL: 遠景と近景の山頂が合わない（差 {d:.0f} m, 標高 {int(elev[i, j])}）", file=sys.stderr)
            sys.exit(1)
    return lines

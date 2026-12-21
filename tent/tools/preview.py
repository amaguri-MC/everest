"""テントの構造の見本画像。java -cp ... TentShapeSelfTest dump の出力（du dy dv KIND）を読む。"""
import subprocess, sys, os
import numpy as np
import matplotlib
matplotlib.use("Agg")
import matplotlib.pyplot as plt

OUT = "/home/claude/agent/tasks/W11"
cells = []
for line in sys.stdin:
    p = line.split()
    if len(p) == 4:
        cells.append((int(p[0]), int(p[1]), int(p[2]), p[3]))

YEL = (0.96, 0.78, 0.16)
ORA = (0.92, 0.48, 0.11)
N = 9
vox = np.zeros((N, N, 5), bool)
col = np.empty(vox.shape + (4,))
# 地面（雪）
vox[:, :, 0] = True
col[:, :, 0] = (0.93, 0.95, 0.98, 1)
for du, dy, dv, k in cells:
    x, y, z = du + 4, dv + 4, dy + 1
    vox[x, y, z] = True
    col[x, y, z] = (*(YEL if k == "WALL" else ORA), 1)
    # 縁の色は黒にしない（面ごとに暗くする代わりに edgecolor を生地色の暗色にする）

def render(elev, azim, name, title):
    fig = plt.figure(figsize=(6, 5))
    ax = fig.add_subplot(111, projection="3d")
    ax.voxels(vox, facecolors=col, edgecolors=(0.55, 0.38, 0.1, 0.9), linewidth=0.5)
    ax.view_init(elev=elev, azim=azim)
    ax.set_box_aspect((N, N, 5))
    ax.set_axis_off()
    ax.set_title(title)
    fig.tight_layout()
    fig.savefig(os.path.join(OUT, name), dpi=110)
    plt.close(fig)

render(24, -60, "preview_door.png", "door side (south)")
render(24, 120, "preview_back.png", "back side")
render(88, -90, "preview_top.png", "top view")

# 断面（中央の dv=0 の面）と平面図を 1 枚に
fig, axs = plt.subplots(1, 3, figsize=(10, 3.4))
def cell_color(k):
    return YEL if k == "WALL" else ORA
# 前面（dv=+側から見る、du-dy）
grid = np.ones((3, 5, 3))
for du, dy, dv, k in cells:
    if dv == 2 and True:
        pass
ax = axs[0]
ax.set_title("section through door (du-dy)")
for du, dy, dv, k in cells:
    if dv == 0 or (dv == 2 and False):
        ax.add_patch(plt.Rectangle((du - .5, dy - .5), 1, 1, fc=cell_color(k), ec=(.55, .38, .1)))
ax.add_patch(plt.Rectangle((-3, -1.5), 6, 1, fc=(.93, .95, .98), ec=(.7, .75, .8)))
ax.set_xlim(-3, 3); ax.set_ylim(-1.5, 3.5); ax.set_aspect("equal"); ax.axis("off")
ax = axs[1]
ax.set_title("floor plan (dy=0): door on bottom")
for du, dy, dv, k in cells:
    if dy == 0:
        ax.add_patch(plt.Rectangle((du - .5, -dv - .5), 1, 1, fc=cell_color(k), ec=(.55, .38, .1)))
for du in (-1, 0, 1):
    for dv in (-1, 0, 1):
        ax.add_patch(plt.Rectangle((du - .5, -dv - .5), 1, 1, fc=(.97, .97, .97), ec=(.8, .8, .8)))
ax.set_xlim(-3, 3); ax.set_ylim(-3, 3); ax.set_aspect("equal"); ax.axis("off")
ax = axs[2]
ax.set_title("roof (dy=2)")
for du, dy, dv, k in cells:
    if dy == 2:
        ax.add_patch(plt.Rectangle((du - .5, -dv - .5), 1, 1, fc=cell_color(k), ec=(.55, .38, .1)))
ax.set_xlim(-3, 3); ax.set_ylim(-3, 3); ax.set_aspect("equal"); ax.axis("off")
fig.tight_layout()
fig.savefig(os.path.join(OUT, "preview_plan.png"), dpi=110)
print("ok")

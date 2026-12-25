"""Trains the network. It first learns from made-up cooks, then goes on with real ones mixed in.

    python fit.py <real rows> <where to write forecast.txt> <made-up rows> ...

The rows come from rows.js. Real cooks are split into five groups, and each is scored by a network that hasn't seen that group,
so the printed errors are for cooks it never saw, asked for their own target all the way through. The one that is saved has seen them all.
"""
import copy, sys, numpy as np, torch
from torch import nn

torch.set_num_threads(3); torch.manual_seed(1)
REAL, OUT, *MADE = sys.argv[1:]
N, HIDDEN, BATCH = 14, 28, 2048
LEVELS = torch.tensor([.1, .25, .5, .75, .9])
rows = lambda f: np.fromfile(f, np.float32).reshape(-1, N + 5)
made, real = np.concatenate([rows(f) for f in MADE]), rows(REAL)
mean, spread = made[:, :N].mean(0), made[:, :N].std(0) + 1e-3


class Rows:
    """Last columns: log of the minutes left, whether it got there, whether it's for scoring only, group, kind."""
    def __init__(s, r):
        s.x = torch.tensor(np.clip((r[:, :N] - mean) / spread, -6, 6)); s.left = torch.tensor(r[:, N]); s.done = torch.tensor(r[:, N + 1] > .5)
        s.exam = torch.tensor(r[:, N + 2] > .5); s.group = torch.tensor(r[:, N + 3]).int(); s.kind = torch.tensor(r[:, N + 4]).int()
        s.weight = 1 / torch.bincount(s.kind)[s.kind].float(); s.weight /= s.weight.mean()     # slow, roast and fast count the same


class Net(nn.Module):
    """Two layers and a shortcut. Gives the middle, and the steps from there to the other levels."""
    def __init__(s):
        super().__init__()
        s.a, s.b, s.c, s.s = nn.Linear(N, HIDDEN), nn.Linear(HIDDEN, HIDDEN), nn.Linear(HIDDEN, 5), nn.Linear(N, 5, bias=False)
        nn.init.zeros_(s.s.weight)

    def forward(s, x):
        o = s.c(torch.tanh(s.b(torch.tanh(s.a(x))))) + s.s(x); up = nn.functional.softplus(o); m = o[:, 2]
        return torch.stack([m - up[:, 1] - up[:, 0], m - up[:, 1], m, m + up[:, 3], m + up[:, 3] + up[:, 4]], 1)


def loss(net, r, i):
    e = r.left[i][:, None] - net(r.x[i])
    l = torch.maximum(LEVELS * e, (LEVELS - 1) * e)
    l = torch.where(r.done[i][:, None], l, LEVELS * e.clamp(min=0))      # not there yet: only too early is wrong
    return (l.sum(1) * r.weight[i]).mean()


def train(net, parts, steps, rate):
    opt = torch.optim.AdamW(net.parameters(), rate, weight_decay=3e-4); plan = torch.optim.lr_scheduler.OneCycleLR(opt, rate, total_steps=steps + 1)
    for _ in range(steps):
        opt.zero_grad(); sum(share * loss(net, r, i[torch.randint(len(i), (n,))]) for r, i, n, share in parts).backward(); opt.step(); plan.step()
    return net


def score(q, r, wide=1.0):
    for k, name in enumerate(("slow", "roast", "fast")):
        i = (r.kind == k) & r.exam; y = r.left[i]; low, mid, high = q[i][:, 0], q[i][:, 2], q[i][:, 4]; off = (torch.exp(mid - y) - 1).abs()
        inside = (y >= mid - wide * (mid - low)) & (y <= mid + wide * (high - mid))
        print(f"  {name:5s} {int(i.sum()):6d} moments: off by {100 * off.median():.0f}%, four in five within {100 * off.quantile(.8):.0f}%, by a factor of two {100 * ((mid - y).abs() > .693).float().mean():.0f}%, in the range {100 * inside.float().mean():.0f}%", flush=True)


def widen(q, r):
    """How much wider the range must be to hold four times out of five for cooks it never saw."""
    for wide in np.arange(1, 3, .01):
        inside = (r.left >= q[:, 2] - wide * (q[:, 2] - q[:, 0])) & (r.left <= q[:, 2] + wide * (q[:, 4] - q[:, 2]))
        if np.mean([inside[(r.kind == k) & r.exam].float().mean() for k in range(3)]) >= .8: break
    return float(wide)


def save(net, wide, file):
    blocks = {"mean": mean, "spread": spread, "a": net.a.weight, "a0": net.a.bias, "b": net.b.weight, "b0": net.b.bias, "c": net.c.weight, "c0": net.c.bias, "s": net.s.weight, "wide": [wide]}
    with open(file, "w", newline="\n") as f:
        f.write("# What the forecast has learned, one line per block of numbers. Made by forecast/train/fit.py, read by Forecast.kt and forecast.js\n")
        for name, v in blocks.items(): f.write(" ".join([name, *(f"{float(x):.4g}" for x in (v.detach().flatten() if torch.is_tensor(v) else v))]) + "\n")


if __name__ == "__main__":
    made, real = Rows(made), Rows(real); every = lambda r: torch.where(~r.exam)[0]
    base = train(Net(), [(made, every(made), BATCH, 1)], 1100, 5e-3)
    print("Real cooks, after made-up ones only:"); score(base(real.x).detach(), real)
    on = lambda i: train(copy.deepcopy(base), [(made, every(made), BATCH // 2, .5), (real, i, BATCH // 2, 1)], 700, 1.5e-3)
    unseen = torch.zeros(len(real.left), 5)
    for g in range(5):
        i = real.group == g; net = on(torch.where(~i & ~real.exam)[0]); unseen[i] = net(real.x[i]).detach()
    wide = widen(unseen, real); print(f"Real cooks it never saw, range {wide:.2f} times wider:"); score(unseen, real, wide)
    save(on(every(real)), wide, OUT)

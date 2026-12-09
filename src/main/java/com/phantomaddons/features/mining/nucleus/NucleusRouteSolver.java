package com.phantomaddons.features.mining.nucleus;

import java.util.ArrayList;
import java.util.Comparator;
import java.util.HashMap;
import java.util.HashSet;
import java.util.List;
import java.util.Map;
import java.util.PriorityQueue;

public final class NucleusRouteSolver {

    public static final double MAX_RANGE = 50.0;
    private static final double EYE = 1.27;              // sneaking eye height above the block you stand on
    private static final int    TURN_COST = 3;
    private static final double SAME_DIRECTION_DEG = 1.0; // two hops closer than this count as the same angle
    private static final double LEG_LINE_TOLERANCE = 3.0;  // how far a platform may sit off the straight line of its leg (the angle rule is stricter)
    private static final long   SEGMENT_BUDGET_NANOS = 12_000_000_000L;
    private static final int    FULL_EVALUATIONS = 250;
    private static final int    START_SHIFT = 10;          // how far the start may move
    private static final double START_SHIFT_SLACK = 2.0;   // ...as long as it ends up no more than this much further away

    public record Pos(int x, int y, int z) {
        double dist(Pos o) {
            double dx = x - o.x, dy = y - o.y, dz = z - o.z;
            return Math.sqrt(dx * dx + dy * dy + dz * dz);
        }
    }

    public record Stop(Pos pos, boolean platform) {}

    public static final class Result {
        public final List<Stop> stops = new ArrayList<>();
        public int warps, turns;
        public double angle, distance;
        public String error;
        public Pos movedStart;
    }

    private record Dir(double x, double y, double z) {
        static Dir between(Pos a, Pos b) {
            double dx = b.x - a.x, dy = b.y - a.y, dz = b.z - a.z;
            double l = Math.sqrt(dx * dx + dy * dy + dz * dz);
            return l < 1e-9 ? null : new Dir(dx / l, dy / l, dz / l);
        }
        double angleTo(Dir o) {
            double d = x * o.x + y * o.y + z * o.z;
            return Math.toDegrees(Math.acos(Math.max(-1, Math.min(1, d))));
        }
    }

    private record HopKey(long from, long to) {}

    private static final class Seg {
        final List<Pos> points = new ArrayList<>(); // every platform/block after the start, ending on the destination
        int warps, turns;
        double angle, distance;
        Dir last;
        List<Pos> vias = List.of();
        Pos landing; // the block the player stands on after the last warp
        Pos start; // set when the route begins somewhere other than the block that was selected
        int weight() { return warps + TURN_COST * turns; }
        boolean betterThan(Seg o) {
            if (o == null) return true;
            if (weight() != o.weight()) return weight() < o.weight();
            if (turns != o.turns) return turns < o.turns;
            if (Math.abs(angle - o.angle) > 1e-6) return angle < o.angle;
            return distance < o.distance - 1e-6;
        }
    }

    private final VoxelGrid grid;
    private final Map<HopKey, Boolean> hopCache = new HashMap<>();
    private final Map<LegKey, Leg> legCache = new HashMap<>();
    private long deadline;
    private Pos legA, legB;
    private boolean shiftStart = true;
    public NucleusRouteSolver allowStartShift(boolean allow) { this.shiftStart = allow; return this; }

    public NucleusRouteSolver(VoxelGrid grid) { this.grid = grid; }

    // ── Entry point ────────────────────────────────────────────────────────────────────────────────

    public Result solve(List<Pos> points, List<Boolean> build) {
        Result out = new Result();
        out.stops.add(new Stop(points.get(0), false));
        Dir incoming = null;
        Seg prevSeg = null;
        for (int i = 1; i < points.size(); i++) {
            Pos from = points.get(i - 1), to = points.get(i);
            boolean isBuild = build.get(i);
            Pos fromCell = (i >= 2 && build.get(i - 1) && prevSeg != null && prevSeg.landing != null) ? prevSeg.landing : from;
            if (from.equals(to)) { out.error = "Selections " + i + " and " + (i + 1) + " are the same block."; return out; }
            deadline = System.nanoTime() + SEGMENT_BUDGET_NANOS;
            Seg seg;
            if (isBuild) {
                if (!platformValid(to)) {
                    out.error = "Selection " + (i + 1) + " cannot hold a platform: glass, ore or mithril is in the 3x3 area above it, or the chunk is not loaded.";
                    return out;
                }
                seg = solveBuild(from, fromCell, to, incoming);
                if (i == 1 && shiftStart) {
                    deadline = System.nanoTime() + SEGMENT_BUDGET_NANOS;
                    Seg moved = improveStartBuild(from, to, seg);
                    if (moved != null && moved.betterThan(seg)) seg = moved;
                }
            } else {
                if (!standable(from) || !standable(to)) {
                    out.error = "Pathfinding needs real blocks with 2 free blocks above them, and selection "
                            + (!standable(from) ? i : i + 1) + " is not one.";
                    return out;
                }
                seg = solvePath(from, to, incoming, i == 1 && shiftStart);
                if (seg != null) seg.landing = to;
            }
            if (seg == null) {
                out.error = "No route found from selection " + i + " to " + (i + 1)
                        + (isBuild ? " (glass, ore or mithril is blocking every way through)."
                                   : " using only existing blocks.");
                return out;
            }
            if (i == 1 && seg.start != null && !seg.start.equals(from)) {
                out.stops.set(0, new Stop(seg.start, false));
                out.movedStart = seg.start;
            }
            for (int k = 0; k < seg.points.size(); k++) {
                out.stops.add(new Stop(seg.points.get(k), isBuild));
            }
            out.warps += seg.warps; out.turns += seg.turns; out.angle += seg.angle; out.distance += seg.distance;
            incoming = seg.last;
            prevSeg = seg;
        }
        return out;
    }

    // ── Block rules ────────────────────────────────────────────────────────────────────────────────

    boolean platformValid(Pos c) {
        for (int dx = -1; dx <= 1; dx++) {
            for (int dz = -1; dz <= 1; dz++) {
                byte floor = grid.get(c.x + dx, c.y, c.z + dz);
                if (floor == VoxelGrid.UNKNOWN || floor == VoxelGrid.NOPLACE) return false;
                for (int h = 1; h <= 2; h++) {
                    if (blocksSpace(grid.get(c.x + dx, c.y + h, c.z + dz))) return false;
                }
            }
        }
        return true;
    }

    boolean standable(Pos p) { return standable(p.x, p.y, p.z); }

    boolean standable(int x, int y, int z) {
        byte floor = grid.get(x, y, z);
        if (floor == VoxelGrid.AIR || floor == VoxelGrid.UNKNOWN || floor == VoxelGrid.NOPLACE) return false;
        return open(grid.get(x, y + 1, z)) && open(grid.get(x, y + 2, z));
    }

    private static boolean open(byte c) { return c == VoxelGrid.AIR || c == VoxelGrid.NOPLACE; }

    private static boolean blocksSpace(byte c) { return c >= VoxelGrid.REGEN && c != VoxelGrid.NOPLACE; }

    private boolean rayClear(int sx, int sy, int sz, int tx, int ty, int tz, boolean strict) {
        double ex = sx + 0.5, ey = sy + 1 + EYE, ez = sz + 0.5;
        double px = tx + 0.5, py = ty + 1 - 1e-3, pz = tz + 0.5;
        double dx = px - ex, dy = py - ey, dz = pz - ez;
        int x = (int) Math.floor(ex), y = (int) Math.floor(ey), z = (int) Math.floor(ez);
        int xe = tx, ye = ty, ze = tz;
        int stepX = dx > 0 ? 1 : -1, stepY = dy > 0 ? 1 : -1, stepZ = dz > 0 ? 1 : -1;
        double tdx = dx == 0 ? Double.MAX_VALUE : Math.abs(1.0 / dx);
        double tdy = dy == 0 ? Double.MAX_VALUE : Math.abs(1.0 / dy);
        double tdz = dz == 0 ? Double.MAX_VALUE : Math.abs(1.0 / dz);
        double tmx = dx == 0 ? Double.MAX_VALUE : (dx > 0 ? (x + 1 - ex) : (ex - x)) * tdx;
        double tmy = dy == 0 ? Double.MAX_VALUE : (dy > 0 ? (y + 1 - ey) : (ey - y)) * tdy;
        double tmz = dz == 0 ? Double.MAX_VALUE : (dz > 0 ? (z + 1 - ez) : (ez - z)) * tdz;
        int guard = (int) (Math.abs(dx) + Math.abs(dy) + Math.abs(dz)) + 6;
        while (guard-- > 0) {
            if (x == xe && y == ye && z == ze) return true;
            byte c = grid.get(x, y, z);
            if (strict ? !open(c) : blocksSpace(c)) return false;
            if (tmx <= tmy && tmx <= tmz) { x += stepX; tmx += tdx; }
            else if (tmy <= tmz)          { y += stepY; tmy += tdy; }
            else                          { z += stepZ; tmz += tdz; }
        }
        return false;
    }

    private static double eyeDistance(Pos from, Pos to) {
        double dx = to.x - from.x, dy = (to.y + 1) - (from.y + 1 + EYE), dz = to.z - from.z;
        return Math.sqrt(dx * dx + dy * dy + dz * dz);
    }

    private long pk(Pos p) {
        return ((long) (p.x - grid.minX) & 0xFFFFF) | (((long) (p.y - grid.minY) & 0xFFF) << 20) | (((long) (p.z - grid.minZ) & 0xFFFFF) << 32);
    }

    private static Pos aimCell(Pos c, Pos from) {
        int[][] offsets = {{1, 0}, {-1, 0}, {0, 1}, {0, -1}};
        Pos best = null;
        long bestD = Long.MAX_VALUE;
        for (int[] o : offsets) {
            Pos a = new Pos(c.x + o[0], c.y, c.z + o[1]);
            long dx = a.x - from.x, dz = a.z - from.z;
            long d = dx * dx + dz * dz;
            if (d < bestD) { bestD = d; best = a; }
        }
        return best;
    }

    private Pos hop(Pos cell, Pos c, boolean toPlat, boolean strict) {
        Pos a = toPlat ? aimCell(c, cell) : c;
        if (a.equals(cell) || eyeDistance(cell, a) > MAX_RANGE) return null;
        HopKey key = new HopKey(pk(cell), pk(a) | (strict ? 1L << 61 : 0));
        Boolean hit = hopCache.get(key);
        if (hit == null) {
            hit = rayClear(cell.x, cell.y, cell.z, a.x, a.y, a.z, strict);
            hopCache.put(key, hit);
        }
        return hit ? a : null;
    }

    private boolean timeUp() { return System.nanoTime() > deadline; }

    // ── Build segments ─────────────────────────────────────────────────────────────────────────────

    private static int hopsFor(double len) { return Math.max(1, (int) Math.ceil(len / MAX_RANGE - 1e-9)); }

    private Seg solveBuild(Pos from, Pos fromCell, Pos to, Dir incoming) {
        Seg best = evaluate(from, fromCell, List.of(), to, incoming);
        int minHops = hopsFor(from.dist(to));

        for (int turns = 1; turns <= 2 && (best == null || minHops + TURN_COST * turns < best.weight()); turns++) {
            if (timeUp()) break;
            Seg found = turns == 1 ? searchOneTurn(from, fromCell, to, incoming, best)
                                   : searchTwoTurns(from, fromCell, to, incoming, best);
            if (found != null && found.betterThan(best)) best = found;
        }
        if (best == null && !timeUp()) best = searchManyTurns(from, fromCell, to, incoming);
        return best;
    }

    private Seg searchManyTurns(Pos from, Pos fromCell, Pos to, Dir incoming) {
        double len = from.dist(to);
        int margin = (int) Math.max(16, Math.min(60, len * 0.7));
        int spacing = 4;
        List<Pos> pts;
        do { pts = lattice(from, to, margin, spacing); spacing += 2; } while (pts.size() > 9000 && spacing <= 16);

        List<Pos> nodes = new ArrayList<>();
        nodes.add(from); nodes.add(to);
        for (Pos p : pts) if (platformValid(p)) nodes.add(p);
        int n = nodes.size();
        Map<Long, Boolean> seen = new HashMap<>();
        java.util.Set<Long> banned = new HashSet<>();

        for (int attempt = 0; attempt < 25 && !timeUp(); attempt++) {
            record St(int node, Dir dir, int bucket, int warps, int turns, double angle, double dist, St prev) {
                double f(double h) { return warps + TURN_COST * turns + h; }
            }
            PriorityQueue<St> open = new PriorityQueue<>(Comparator
                    .comparingDouble((St s) -> s.warps() + TURN_COST * s.turns() + hopsFor(nodes.get(s.node()).dist(to)))
                    .thenComparingInt(St::turns).thenComparingDouble(St::angle).thenComparingDouble(St::dist));
            HashSet<Long> closed = new HashSet<>();
            open.add(new St(0, incoming, bucketOf(incoming), 0, 0, 0, 0, null));
            St goal = null;
            while (!open.isEmpty() && !timeUp()) {
                St s = open.poll();
                if (!closed.add((long) s.node() * 1_000_000L + s.bucket() + 1)) continue;
                if (s.node() == 1) { goal = s; break; }
                Pos u = nodes.get(s.node());
                for (int v = 0; v < n; v++) {
                    if (v == s.node() || v == 0) continue;
                    Pos w = nodes.get(v);
                    double d = u.dist(w);
                    if (d < 3 || d > 160) continue;
                    long ek = (long) s.node() * n + v;
                    if (banned.contains(ek)) continue;
                    Boolean vis = seen.get(ek);
                    if (vis == null) { vis = rayClear(u.x, u.y, u.z, w.x, w.y, w.z, false); seen.put(ek, vis); }
                    if (!vis) continue;
                    Dir dir = Dir.between(u, w);
                    int turns = s.turns();
                    double angle = s.angle();
                    if (s.dir() != null) {
                        double a = s.dir().angleTo(dir);
                        if (a > SAME_DIRECTION_DEG) { turns++; angle += a; }
                    }
                    int bucket = bucketOf(dir);
                    if (closed.contains((long) v * 1_000_000L + bucket + 1)) continue;
                    open.add(new St(v, dir, bucket, s.warps() + hopsFor(d), turns, angle, s.dist() + d, s));
                }
            }
            if (goal == null) return null;

            List<Integer> chain = new ArrayList<>();
            for (St s = goal; s != null; s = s.prev()) chain.add(0, s.node());
            // Find a leg that cannot actually be built; ban it and search again.
            boolean ok = true;
            Pos cur = from, cell = fromCell;
            List<Pos> vias = new ArrayList<>();
            for (int i = 1; i < chain.size(); i++) {
                Pos next = nodes.get(chain.get(i));
                Leg leg = solveLeg(cur, cell, next);
                if (leg == null) {
                    banned.add((long) chain.get(i - 1) * n + chain.get(i));
                    ok = false;
                    break;
                }
                if (i < chain.size() - 1) vias.add(next);
                cur = next;
                cell = leg.cells().get(leg.cells().size() - 1);
            }
            if (ok) return evaluate(from, fromCell, vias, to, incoming);
        }
        return null;
    }

    private Seg evaluate(Pos from, Pos fromCell, List<Pos> vias, Pos to, Dir incoming) {
        Seg seg = new Seg();
        Pos cur = from, cell = fromCell;
        Dir prev = incoming;
        for (int i = 0; i <= vias.size(); i++) {
            Pos next = i < vias.size() ? vias.get(i) : to;
            Leg leg = solveLeg(cur, cell, next);
            if (leg == null) return null;
            for (int k = 0; k < leg.centers().size(); k++) {
                Pos a = leg.cells().get(k);
                Dir d = Dir.between(cell, a);
                if (d == null) return null;
                if (prev != null) {
                    double ang = prev.angleTo(d);
                    if (ang > SAME_DIRECTION_DEG) { seg.turns++; seg.angle += ang; }
                }
                seg.distance += cell.dist(a);
                seg.points.add(leg.centers().get(k));
                seg.warps++;
                prev = d;
                cell = a;
            }
            cur = next;
        }
        seg.last = prev;
        seg.vias = vias;
        seg.landing = cell;
        return seg;
    }

    private boolean buildStartSpot(Pos c) {
        byte floor = grid.get(c.x, c.y, c.z);
        if (floor == VoxelGrid.UNKNOWN || floor == VoxelGrid.NOPLACE) return false;
        return open(grid.get(c.x, c.y + 1, c.z)) && open(grid.get(c.x, c.y + 2, c.z));
    }

    private Seg improveStartBuild(Pos from, Pos to, Seg base) {
        record C(Pos p, int lb, double d) {}
        int ref = base == null ? Integer.MAX_VALUE : base.weight();
        double limit = from.dist(to) + START_SHIFT_SLACK;
        List<C> list = new ArrayList<>();
        for (int dx = -START_SHIFT; dx <= START_SHIFT; dx++)
            for (int dy = -START_SHIFT; dy <= START_SHIFT; dy++)
                for (int dz = -START_SHIFT; dz <= START_SHIFT; dz++) {
                    if ((dx == 0 && dy == 0 && dz == 0) || dx * dx + dy * dy + dz * dz > START_SHIFT * START_SHIFT) continue;
                    Pos c = new Pos(from.x + dx, from.y + dy, from.z + dz);
                    double d = c.dist(to);
                    if (d > limit || !buildStartSpot(c)) continue;
                    int lb = hopsFor(d);
                    if (lb >= ref) continue;
                    list.add(new C(c, lb, d));
                }
        list.sort(Comparator.comparingInt(C::lb).thenComparingDouble(C::d));

        Seg best = null;
        List<C> visible = new ArrayList<>();
        for (C c : list) {
            if (timeUp()) break;
            Seg cur = best != null ? best : base;
            if (cur != null && c.lb() >= cur.weight()) break;
            if (!rayClear(c.p().x, c.p().y, c.p().z, to.x, to.y, to.z, false)) continue;
            visible.add(c);
            Seg s = evaluate(c.p(), c.p(), List.of(), to, null);
            if (s != null) {
                s.start = c.p();
                if (s.betterThan(cur)) best = s;
            }
        }
        int tried = 0;
        for (C c : visible) {
            if (tried >= 6 || timeUp()) break;
            Seg cur = best != null ? best : base;
            if (cur != null && c.lb() + TURN_COST >= cur.weight()) continue;
            tried++;
            Seg s = searchOneTurn(c.p(), c.p(), to, null, cur);
            if (s != null) {
                s.start = c.p();
                if (s.betterThan(cur)) best = s;
            }
        }
        return best;
    }

    private Seg searchOneTurn(Pos from, Pos fromCell, Pos to, Dir incoming, Seg best) {
        double len = from.dist(to);
        int spacing = len < 60 ? 2 : 4;
        int margin = (int) Math.max(10, Math.min(45, len * 0.45));
        List<Pos> lattice = lattice(from, to, margin, spacing);

        record Cand(Pos v, int lb, double length) {}
        List<Cand> cands = new ArrayList<>();
        for (Pos v : lattice) {
            if (timeUp()) break;
            int lb = hopsFor(from.dist(v)) + hopsFor(v.dist(to)) + TURN_COST;
            if (best != null && lb > best.weight()) continue;
            if (!platformValid(v)) continue;
            if (!rayClear(from.x, from.y, from.z, v.x, v.y, v.z, false)) continue;
            if (!rayClear(v.x, v.y, v.z, to.x, to.y, to.z, false)) continue;
            cands.add(new Cand(v, lb, from.dist(v) + v.dist(to)));
        }
        cands.sort(Comparator.comparingInt(Cand::lb).thenComparingDouble(Cand::length));

        Seg found = null;
        int evaluated = 0;
        for (Cand c : cands) {
            if (evaluated >= FULL_EVALUATIONS || timeUp()) break;
            Seg ref = found != null ? found : best;
            if (ref != null && c.lb() > ref.weight()) break;
            evaluated++;
            Seg s = evaluate(from, fromCell, List.of(c.v()), to, incoming);
            if (s != null && s.betterThan(found)) found = s;
        }
        if (found != null && spacing > 1) {
            // Polish: try every nearby block as the turning point.
            Pos centre = found.vias.size() == 1 ? found.vias.get(0) : null;
            if (centre != null) {
                int r = spacing - 1;
                for (int dx = -r; dx <= r && !timeUp(); dx++) for (int dy = -r; dy <= r; dy++) for (int dz = -r; dz <= r; dz++) {
                    if (dx == 0 && dy == 0 && dz == 0) continue;
                    Pos v = new Pos(centre.x + dx, centre.y + dy, centre.z + dz);
                    if (!platformValid(v)) continue;
                    if (hopsFor(from.dist(v)) + hopsFor(v.dist(to)) + TURN_COST > found.weight()) continue;
                    Seg s = evaluate(from, fromCell, List.of(v), to, incoming);
                    if (s != null && s.betterThan(found)) found = s;
                }
            }
        }
        return found;
    }

    private Seg searchTwoTurns(Pos from, Pos fromCell, Pos to, Dir incoming, Seg best) {
        double len = from.dist(to);
        int spacing = len < 60 ? 4 : 6;
        int margin = (int) Math.max(14, Math.min(50, len * 0.6));
        List<Pos> lattice = lattice(from, to, margin, spacing);

        List<Pos> seen = new ArrayList<>(), reach = new ArrayList<>();
        for (Pos v : lattice) {
            if (timeUp()) return null;
            if (!platformValid(v)) continue;
            if (rayClear(from.x, from.y, from.z, v.x, v.y, v.z, false)) seen.add(v);
            if (rayClear(v.x, v.y, v.z, to.x, to.y, to.z, false)) reach.add(v);
        }

        record Cand(Pos a, Pos b, int lb, double length) {}
        PriorityQueue<Cand> keep = new PriorityQueue<>(
                Comparator.comparingInt(Cand::lb).thenComparingDouble(Cand::length).reversed());
        int limit = 600;
        for (Pos a : seen) {
            int la = hopsFor(from.dist(a));
            for (Pos b : reach) {
                if (a.equals(b)) continue;
                int lb = la + hopsFor(a.dist(b)) + hopsFor(b.dist(to)) + 2 * TURN_COST;
                if (best != null && lb > best.weight()) continue;
                double length = from.dist(a) + a.dist(b) + b.dist(to);
                if (keep.size() >= limit) {
                    Cand worst = keep.peek();
                    if (lb > worst.lb() || (lb == worst.lb() && length >= worst.length())) continue;
                }
                if (!rayClear(a.x, a.y, a.z, b.x, b.y, b.z, false)) continue;
                keep.add(new Cand(a, b, lb, length));
                if (keep.size() > limit) keep.poll();
            }
            if (timeUp()) break;
        }
        List<Cand> cands = new ArrayList<>(keep);
        cands.sort(Comparator.comparingInt(Cand::lb).thenComparingDouble(Cand::length));

        Seg found = null;
        int evaluated = 0;
        for (Cand c : cands) {
            if (evaluated >= FULL_EVALUATIONS || timeUp()) break;
            Seg ref = found != null ? found : best;
            if (ref != null && c.lb() > ref.weight()) break;
            evaluated++;
            Seg s = evaluate(from, fromCell, List.of(c.a(), c.b()), to, incoming);
            if (s != null && s.betterThan(found)) found = s;
        }
        return found;
    }

    private List<Pos> lattice(Pos a, Pos b, int margin, int spacing) {
        int x0 = Math.min(a.x, b.x) - margin, x1 = Math.max(a.x, b.x) + margin;
        int y0 = Math.min(a.y, b.y) - margin, y1 = Math.max(a.y, b.y) + margin;
        int z0 = Math.min(a.z, b.z) - margin, z1 = Math.max(a.z, b.z) + margin;
        x0 = Math.max(x0, grid.minX + 2); x1 = Math.min(x1, grid.minX + grid.sx - 3);
        y0 = Math.max(y0, grid.minY + 1); y1 = Math.min(y1, grid.minY + grid.sy - 4);
        z0 = Math.max(z0, grid.minZ + 2); z1 = Math.min(z1, grid.minZ + grid.sz - 3);
        List<Pos> out = new ArrayList<>();
        for (int y = a.y + Math.floorDiv(y0 - a.y, spacing) * spacing; y <= y1; y += spacing) {
            if (y < y0) continue;
            for (int z = a.z + Math.floorDiv(z0 - a.z, spacing) * spacing; z <= z1; z += spacing) {
                if (z < z0) continue;
                for (int x = a.x + Math.floorDiv(x0 - a.x, spacing) * spacing; x <= x1; x += spacing) {
                    if (x < x0) continue;
                    Pos p = new Pos(x, y, z);
                    if (p.dist(a) < 3 || p.dist(b) < 3) continue;
                    out.add(p);
                }
            }
        }
        return out;
    }

    private record LegKey(Pos a, Pos cell, Pos b) {}
    private record FailKey(Pos cur, Pos cell, int bucket, int left) {}

    private record Leg(List<Pos> centers, List<Pos> cells) {}

    private Leg solveLeg(Pos a, Pos cell, Pos b) {
        LegKey key = new LegKey(a, cell, b);
        if (legCache.containsKey(key)) return legCache.get(key);
        Leg result = null;
        double len = a.dist(b);
        int nmin = hopsFor(len);
        legA = a; legB = b;
        for (int n = nmin; n <= nmin + 2 && result == null && !timeUp(); n++) {
            Leg out = new Leg(new ArrayList<>(), new ArrayList<>());
            if (legDfs(a, cell, null, n, new HashSet<>(), out)) result = out;
        }
        legCache.put(key, result);
        return result;
    }

    private boolean legDfs(Pos cur, Pos cell, Dir prevDir, int left, HashSet<FailKey> failed, Leg out) {
        Pos b = legB;
        if (left == 1) {
            Pos aim = hop(cell, b, true, false);
            if (aim == null) return false;
            Dir d = Dir.between(cell, aim);
            if (d == null || (prevDir != null && prevDir.angleTo(d) > SAME_DIRECTION_DEG)) return false;
            out.centers().add(b);
            out.cells().add(aim);
            return true;
        }
        FailKey fk = new FailKey(cur, cell, bucketOf(prevDir), left);
        if (failed.contains(fk)) return false;
        double remaining = cur.dist(b);
        double ux = (b.x - cur.x) / remaining, uy = (b.y - cur.y) / remaining, uz = (b.z - cur.z) / remaining;
        int sMax = (int) Math.floor(Math.min(MAX_RANGE, remaining - 1));
        int sMin = (int) Math.ceil(Math.max(1, remaining - MAX_RANGE * (left - 1)));
        HashSet<Pos> tried = new HashSet<>();
        for (int s = sMax; s >= sMin; s--) {
            int bx = (int) Math.round(cur.x + ux * s), by = (int) Math.round(cur.y + uy * s), bz = (int) Math.round(cur.z + uz * s);
            for (int v = 0; v < 7; v++) {
                int x = bx + (v == 1 ? 1 : v == 2 ? -1 : 0);
                int y = by + (v == 3 ? 1 : v == 4 ? -1 : 0);
                int z = bz + (v == 5 ? 1 : v == 6 ? -1 : 0);
                Pos c = new Pos(x, y, z);
                if (c.equals(cur) || c.equals(b) || !tried.add(c)) continue;
                if (distanceToLeg(c) > LEG_LINE_TOLERANCE) continue;
                double step = cur.dist(c);
                if (step < 1 || step > MAX_RANGE) continue;
                if ((c.x - cur.x) * ux + (c.y - cur.y) * uy + (c.z - cur.z) * uz < 0.5) continue;
                if (c.dist(b) > MAX_RANGE * (left - 1)) continue;
                if (!platformValid(c)) continue;
                Pos aim = hop(cell, c, true, false);
                if (aim == null) continue;
                Dir d = Dir.between(cell, aim);
                if (d == null || (prevDir != null && prevDir.angleTo(d) > SAME_DIRECTION_DEG)) continue;
                out.centers().add(c);
                out.cells().add(aim);
                if (legDfs(c, aim, d, left - 1, failed, out)) return true;
                out.centers().remove(out.centers().size() - 1);
                out.cells().remove(out.cells().size() - 1);
                if (timeUp()) return false;
            }
        }
        failed.add(fk);
        return false;
    }

    private double distanceToLeg(Pos p) {
        double dx = legB.x - legA.x, dy = legB.y - legA.y, dz = legB.z - legA.z;
        double l2 = dx * dx + dy * dy + dz * dz;
        double px = p.x - legA.x, py = p.y - legA.y, pz = p.z - legA.z;
        double t = Math.max(0, Math.min(1, (px * dx + py * dy + pz * dz) / l2));
        double ex = px - dx * t, ey = py - dy * t, ez = pz - dz * t;
        return Math.sqrt(ex * ex + ey * ey + ez * ez);
    }

    // ── Path segments: existing blocks only ────────────────────────────────────────────────────────

    private static final class State {
        final int node;
        final Dir dir;
        final int bucket, warps, turns;
        final double angle, distance;
        final State prev;
        double h;
        State(int node, Dir dir, int bucket, int warps, int turns, double angle, double distance, State prev) {
            this.node = node; this.dir = dir; this.bucket = bucket; this.warps = warps; this.turns = turns;
            this.angle = angle; this.distance = distance; this.prev = prev;
        }
        double f() { return warps + TURN_COST * turns + h; }
    }

    private static int bucketOf(Dir d) {
        if (d == null) return -1;
        int yaw = (int) Math.floor(Math.toDegrees(Math.atan2(d.x, d.z)) / SAME_DIRECTION_DEG);
        int pitch = (int) Math.floor(Math.toDegrees(Math.asin(Math.max(-1, Math.min(1, d.y)))) / SAME_DIRECTION_DEG);
        return (yaw + 200) * 1000 + (pitch + 100);
    }

    private Seg solvePath(Pos from, Pos to, Dir incoming, boolean shiftStart) {
        int margin = 36;
        int x0 = Math.max(Math.min(from.x, to.x) - margin, grid.minX), x1 = Math.min(Math.max(from.x, to.x) + margin, grid.minX + grid.sx - 1);
        int y0 = Math.max(Math.min(from.y, to.y) - margin, grid.minY), y1 = Math.min(Math.max(from.y, to.y) + margin, grid.minY + grid.sy - 1);
        int z0 = Math.max(Math.min(from.z, to.z) - margin, grid.minZ), z1 = Math.min(Math.max(from.z, to.z) + margin, grid.minZ + grid.sz - 1);

        List<int[]> nodes = new ArrayList<>();
        Map<Long, List<Integer>> buckets = new HashMap<>();
        int startNode = -1, goalNode = -1;
        for (int y = y0; y <= y1; y++) for (int z = z0; z <= z1; z++) for (int x = x0; x <= x1; x++) {
            if (!standable(x, y, z)) continue;
            int id = nodes.size();
            nodes.add(new int[]{x, y, z});
            buckets.computeIfAbsent(bucketKey(x >> 4, y >> 4, z >> 4), k -> new ArrayList<>()).add(id);
            if (x == from.x && y == from.y && z == from.z) startNode = id;
            if (x == to.x && y == to.y && z == to.z) goalNode = id;
        }
        if (startNode < 0 || goalNode < 0) return null;

        int[][] neighbours = new int[nodes.size()][];
        PriorityQueue<State> open = new PriorityQueue<>((p, q) -> {
            int c = Double.compare(p.f(), q.f());
            if (c != 0) return c;
            c = Integer.compare(p.turns, q.turns);
            if (c != 0) return c;
            c = Double.compare(p.angle, q.angle);
            if (c != 0) return c;
            return Double.compare(p.distance, q.distance);
        });
        HashSet<Long> closed = new HashSet<>();
        State s0 = new State(startNode, incoming, bucketOf(incoming), 0, 0, 0, 0, null);
        s0.h = hopsFor(from.dist(to));
        open.add(s0);
        if (shiftStart) {
            // Every existing block close to the start is another place the route may begin.
            double limit = from.dist(to) + START_SHIFT_SLACK;
            for (int id = 0; id < nodes.size(); id++) {
                if (id == startNode) continue;
                int[] n = nodes.get(id);
                int dx = n[0] - from.x, dy = n[1] - from.y, dz = n[2] - from.z;
                if (dx * dx + dy * dy + dz * dz > START_SHIFT * START_SHIFT) continue;
                Pos c = new Pos(n[0], n[1], n[2]);
                if (c.dist(to) > limit) continue;
                State alt = new State(id, null, -1, 0, 0, 0, 0, null);
                alt.h = hopsFor(c.dist(to));
                open.add(alt);
            }
        }

        while (!open.isEmpty()) {
            if (timeUp()) return null;
            State s = open.poll();
            if (!closed.add((long) s.node * 1_000_000L + s.bucket + 1)) continue;
            if (s.node == goalNode) return finishPath(s, nodes);

            int[] n = nodes.get(s.node);
            Pos here = new Pos(n[0], n[1], n[2]);
            if (neighbours[s.node] == null) neighbours[s.node] = visibleFrom(here, nodes, buckets);
            for (int v : neighbours[s.node]) {
                int[] m = nodes.get(v);
                Pos there = new Pos(m[0], m[1], m[2]);
                Dir d = Dir.between(here, there);
                if (d == null) continue;
                int turns = s.turns;
                double angle = s.angle;
                if (s.dir != null) {
                    double a = s.dir.angleTo(d);
                    if (a > SAME_DIRECTION_DEG) { turns++; angle += a; }
                }
                int bucket = bucketOf(d);
                if (closed.contains((long) v * 1_000_000L + bucket + 1)) continue;
                State ns = new State(v, d, bucket, s.warps + 1, turns, angle, s.distance + here.dist(there), s);
                ns.h = hopsFor(there.dist(to));
                open.add(ns);
            }
        }
        return null;
    }

    private static long bucketKey(int x, int y, int z) {
        return ((long) (x & 0xFFFFF)) | ((long) (y & 0xFFF) << 20) | ((long) (z & 0xFFFFF) << 32);
    }

    private int[] visibleFrom(Pos here, List<int[]> nodes, Map<Long, List<Integer>> buckets) {
        int r = (int) Math.ceil(MAX_RANGE) + 1;
        List<Integer> out = new ArrayList<>();
        for (int by = (here.y - r) >> 4; by <= (here.y + r) >> 4; by++)
            for (int bz = (here.z - r) >> 4; bz <= (here.z + r) >> 4; bz++)
                for (int bx = (here.x - r) >> 4; bx <= (here.x + r) >> 4; bx++) {
                    List<Integer> list = buckets.get(bucketKey(bx, by, bz));
                    if (list == null) continue;
                    for (int id : list) {
                        int[] m = nodes.get(id);
                        if (m[0] == here.x && m[1] == here.y && m[2] == here.z) continue;
                        Pos there = new Pos(m[0], m[1], m[2]);
                        if (eyeDistance(here, there) > MAX_RANGE) continue;
                        if (rayClear(here.x, here.y, here.z, there.x, there.y, there.z, true)) out.add(id);
                    }
                }
        int[] arr = new int[out.size()];
        for (int i = 0; i < arr.length; i++) arr[i] = out.get(i);
        return arr;
    }

    private Seg finishPath(State goal, List<int[]> nodes) {
        Seg seg = new Seg();
        seg.warps = goal.warps; seg.turns = goal.turns; seg.angle = goal.angle; seg.distance = goal.distance;
        seg.last = goal.dir;
        List<Pos> rev = new ArrayList<>();
        State root = goal;
        for (State s = goal; s.prev != null; s = s.prev) {
            int[] n = nodes.get(s.node);
            rev.add(new Pos(n[0], n[1], n[2]));
            root = s.prev;
        }
        int[] r = nodes.get(root.node);
        seg.start = new Pos(r[0], r[1], r[2]);
        for (int i = rev.size() - 1; i >= 0; i--) seg.points.add(rev.get(i));
        return seg;
    }
}

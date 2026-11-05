package com.example.aeronautics_ik.locomotion;

import org.joml.Vector2d;
import org.joml.Vector3d;
import org.joml.Vector3dc;

import java.util.ArrayList;
import java.util.Comparator;
import java.util.List;

/**
 * The area enclosed by the planted feet, seen from above (projected on the plane perpendicular to gravity).
 * The ship is statically stable while its centre of mass is inside it.
 */
public final class SupportPolygon {

    private final List<Vector2d> hull;
    private final Vector3d e1, e2;

    private SupportPolygon(List<Vector2d> hull, Vector3d e1, Vector3d e2) {
        this.hull = hull;
        this.e1 = e1;
        this.e2 = e2;
    }

    public static SupportPolygon of(List<? extends Vector3dc> feet, Vector3dc up) {
        Vector3d e1 = Math.abs(up.y()) < 0.9 ? new Vector3d(0, 1, 0).cross(up) : new Vector3d(1, 0, 0).cross(up);
        e1.normalize();
        Vector3d e2 = new Vector3d(up).cross(e1).normalize();
        List<Vector2d> pts = new ArrayList<>();
        for (Vector3dc f : feet) pts.add(new Vector2d(f.dot(e1), f.dot(e2)));
        return new SupportPolygon(convexHull(pts), e1, e2);
    }

    /** Hull corners in world space at the height of {@code reference}, in order (for drawing). */
    public List<Vector3d> corners(Vector3dc reference, Vector3dc up) {
        double h = reference.dot(up);
        List<Vector3d> out = new ArrayList<>();
        for (Vector2d p : hull) out.add(new Vector3d(e1).mul(p.x).fma(p.y, e2).fma(h, up));
        return out;
    }

    /**
     * Signed distance from the point (projected) to the polygon's edge: positive inside.
     * Fewer than three feet enclose no area, so the result is negative infinity.
     */
    public double depth(Vector3dc point) {
        if (hull.size() < 3) return Double.NEGATIVE_INFINITY;
        Vector2d p = new Vector2d(point.dot(e1), point.dot(e2));
        double min = Double.POSITIVE_INFINITY;
        for (int i = 0; i < hull.size(); i++) {
            Vector2d a = hull.get(i), b = hull.get((i + 1) % hull.size());
            double ex = b.x - a.x, ey = b.y - a.y;
            double len = Math.hypot(ex, ey);
            if (len < 1e-9) continue;
            double cross = (ex * (p.y - a.y) - ey * (p.x - a.x)) / len;   // > 0 inside a counter-clockwise hull
            min = Math.min(min, cross);
        }
        return min;
    }

    public boolean contains(Vector3dc point, double margin) {
        return depth(point) >= margin;
    }

    public int size() {
        return hull.size();
    }

    /** Andrew's monotone chain; counter-clockwise, no repeated last point. */
    private static List<Vector2d> convexHull(List<Vector2d> pts) {
        List<Vector2d> p = new ArrayList<>(pts);
        p.sort(Comparator.<Vector2d>comparingDouble(v -> v.x).thenComparingDouble(v -> v.y));
        if (p.size() < 3) return p;
        List<Vector2d> h = new ArrayList<>();
        for (int pass = 0; pass < 2; pass++) {
            int start = h.size();
            for (Vector2d v : p) {
                while (h.size() >= start + 2 && turn(h.get(h.size() - 2), h.get(h.size() - 1), v) <= 0) h.remove(h.size() - 1);
                h.add(v);
            }
            h.remove(h.size() - 1);
            java.util.Collections.reverse(p);
        }
        return h;
    }

    private static double turn(Vector2d a, Vector2d b, Vector2d c) {
        return (b.x - a.x) * (c.y - a.y) - (b.y - a.y) * (c.x - a.x);
    }
}

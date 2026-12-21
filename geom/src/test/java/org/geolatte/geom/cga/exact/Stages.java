package org.geolatte.geom.cga.exact;

import org.geolatte.geom.PositionSequence;

/**
 * Test access to the package-private stages of the staged predicates and constructions, for the exact-answer
 * dataset tests in {@code org.geolatte.geom.cga.exact.datasets}.
 *
 * <p>The stages are not part of the public API: each may answer {@link #UNDECIDED}, and only its combination is
 * public. The dataset tests check that no stage is ever wrong. This class lives in the test sources only and
 * forwards each call unchanged.</p>
 */
public final class Stages {

    /**
     * The answer of a stage that cannot decide
     */
    public static final int UNDECIDED = Predicates.UNDECIDED;

    private Stages() {
    }

    public static int inCircleErrorBound(double ax, double ay, double bx, double by, double cx, double cy,
                                         double dx, double dy) {
        return Predicates.inCircleErrorBound(ax, ay, bx, by, cx, cy, dx, dy);
    }

    public static int inCircleExpansion(double ax, double ay, double bx, double by, double cx, double cy,
                                        double dx, double dy) {
        return Predicates.inCircleExpansion(ax, ay, bx, by, cx, cy, dx, dy);
    }

    public static int inCircleFilter(double ax, double ay, double bx, double by, double cx, double cy,
                                     double dx, double dy) {
        return Predicates.inCircleFilter(ax, ay, bx, by, cx, cy, dx, dy);
    }

    public static ExactSum inCircleTerms(double ax, double ay, double bx, double by, double cx, double cy,
                                         double dx, double dy) {
        return Predicates.inCircleTerms(ax, ay, bx, by, cx, cy, dx, dy);
    }

    public static int inCircleBig(double ax, double ay, double bx, double by, double cx, double cy,
                                  double dx, double dy) {
        return Predicates.inCircleBig(ax, ay, bx, by, cx, cy, dx, dy);
    }

    public static int ringOrientationErrorBound(PositionSequence<?> positions) {
        return Predicates.ringOrientationErrorBound(positions);
    }

    public static int ringOrientationErrorBound(double[] xs, double[] ys, int n) {
        return Predicates.ringOrientationErrorBound(xs, ys, n);
    }

    public static int ringOrientationFilter(double[] xs, double[] ys, int n) {
        return Predicates.ringOrientationFilter(xs, ys, n);
    }

    public static double[] circumcenterDoubleWord(double ax, double ay, double bx, double by, double cx, double cy) {
        return Constructions.circumcenterDoubleWord(ax, ay, bx, by, cx, cy);
    }

    public static double circumcenterExactly(boolean yAxis, double ax, double ay, double bx, double by, double cx,
                                             double cy) {
        return Constructions.circumcenterExactly(yAxis, ax, ay, bx, by, cx, cy);
    }
}

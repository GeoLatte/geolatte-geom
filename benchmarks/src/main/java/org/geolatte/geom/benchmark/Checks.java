package org.geolatte.geom.benchmark;

/**
 * Checks that two libraries give the same answer, before they are timed. A benchmark of a wrong answer is worthless.
 */
public final class Checks {

    private Checks() {
    }

    /**
     * @throws IllegalStateException if the values differ by more than the relative tolerance
     */
    public static void sameValue(String what, double ours, double theirs, double tolerance) {
        if (!(Math.abs(ours - theirs) <= tolerance * Math.abs(theirs))) {
            throw new IllegalStateException(what + " differs: GeoLatte " + ours + ", JTS " + theirs);
        }
    }

    /**
     * @throws IllegalStateException if the results are not equal
     */
    public static void same(String what, Object ours, Object theirs) {
        if (!ours.equals(theirs)) {
            throw new IllegalStateException(what + " differs: GeoLatte " + ours + ", JTS " + theirs);
        }
    }
}

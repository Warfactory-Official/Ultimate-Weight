package com.wf.wfweight.core;

public final class WeightResolutionContext {
    private static final ThreadLocal<Integer> DEPTH = new ThreadLocal<Integer>();
    private static final ThreadLocal<Boolean> UNCACHEABLE = new ThreadLocal<Boolean>();

    private WeightResolutionContext() {
    }

    public static int currentDepth() {
        Integer depth = DEPTH.get();
        return depth == null ? 0 : depth.intValue();
    }

    public static Integer setDepth(int depth) {
        Integer previous = DEPTH.get();
        DEPTH.set(Integer.valueOf(depth));
        return previous;
    }

    public static void restoreDepth(Integer previous) {
        if (previous == null) {
            DEPTH.remove();
            return;
        }
        DEPTH.set(previous);
    }

    static boolean uncacheable() {
        return Boolean.TRUE.equals(UNCACHEABLE.get());
    }

    static void markUncacheable() {
        UNCACHEABLE.set(Boolean.TRUE);
    }

    /** @return the enclosing resolution's state, for {@link #endCacheable} */
    static boolean beginCacheable() {
        boolean outer = uncacheable();
        UNCACHEABLE.remove();
        return outer;
    }

    /** An uncacheable stack makes its container uncacheable; the outermost call clears. */
    static void endCacheable(boolean outer) {
        if (currentDepth() == 0) {
            UNCACHEABLE.remove();
        } else if (outer) {
            UNCACHEABLE.set(Boolean.TRUE);
        }
    }
}

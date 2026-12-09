package com.phantomaddons.features.supplies.tentaclereach;

public final class KnownTentacleSpots {

    private static final double TOLERANCE = 1.0;   // how far from the spot a cube may be and still count

    private static final int[][] SPOTS = {
            { -129, -74 }, { -87, -145 }, { -127, -146 }, { -102, -154 }, { -115, -140 }, { -56, -96 },
            { -80, -66 }, { -148, -126 }, { -53, -133 }, { -50, -84 }, { -147, -73 }, { -141, -112 },
            { -146, -141 }, { -121, -159 }, { -95, -162 }, { -131, -58 }, { -68, -151 }, { -97, -72 },
            { -157, -117 }, { -46, -108 }, { -157, -95 }, { -65, -64 }, { -84, -53 }, { -65, -130 },
            { -71, -80 }, { -106, -50 }, { -125, -78 }, { -88, -139 }, { -67, -112 }, { -57, -93 },
    };

    private KnownTentacleSpots() {}

    public static boolean isKnown(double x, double z) {
        for (int[] s : SPOTS) {
            if (Math.abs(x - s[0]) <= TOLERANCE && Math.abs(z - s[1]) <= TOLERANCE) return true;
        }
        return false;
    }
}

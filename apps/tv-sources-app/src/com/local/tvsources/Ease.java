package com.local.tvsources;

// Recovered 2026-11-30 from the installed 1.1 build (its source was never committed) with jadx 1.5.1. See README.

final class Ease {
    private static float bez(float f, float f2, float f3) {
        float f4 = 1.0f - f3;
        float f5 = 3.0f * f4;
        return (f4 * f5 * f3 * f) + (f5 * f3 * f3 * f2) + (f3 * f3 * f3);
    }

    static float clamp01(float f) {
        float f2 = 0.0f;
        if (f >= 0.0f) {
            f2 = 1.0f;
            if (f <= 1.0f) {
                return f;
            }
        }
        return f2;
    }

    private static float dbez(float f, float f2, float f3) {
        float f4 = 1.0f - f3;
        return (f4 * 3.0f * f4 * f) + (f4 * 6.0f * f3 * (f2 - f)) + (3.0f * f3 * f3 * (1.0f - f2));
    }

    private Ease() {
    }

    static float bezier(float f, float f2, float f3, float f4, float f5) {
        float clamp01 = clamp01(f5);
        float f6 = clamp01;
        for (int i = 0; i < 8; i++) {
            float bez = bez(f, f3, f6);
            float dbez = dbez(f, f3, f6);
            if (Math.abs(dbez) < 1.0E-5f) {
                break;
            }
            f6 = clamp01(f6 - ((bez - clamp01) / dbez));
        }
        return bez(f2, f4, f6);
    }

    static float smooth(float f) {
        float clamp01 = clamp01(f);
        return clamp01 * clamp01 * (3.0f - (clamp01 * 2.0f));
    }
}

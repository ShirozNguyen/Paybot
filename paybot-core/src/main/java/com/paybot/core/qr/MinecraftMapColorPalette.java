package com.paybot.core.qr;

/**
 * Full standard Minecraft MapColor RGB palette matcher (base colors 1..61 x 4 shade multipliers).
 * Enables Fabric, Quilt, Forge, and NeoForge map items to display vivid colored QR logos
 * (such as the VietQR crimson heart) instead of 2-color black &amp; white.
 */
public final class MinecraftMapColorPalette {

    // Base MapColor RGB values (indices 1..61, compatible with Minecraft 1.16 through 26.4+)
    private static final int[][] BASE_COLORS = {
            {127, 178, 56},  // 1  GRASS
            {247, 233, 163}, // 2  SAND
            {199, 199, 199}, // 3  WOOL
            {255, 0, 0},     // 4  FIRE
            {160, 160, 255}, // 5  ICE
            {167, 167, 167}, // 6  METAL
            {0, 124, 0},     // 7  PLANT
            {255, 255, 255}, // 8  SNOW
            {164, 168, 184}, // 9  CLAY
            {151, 109, 77},  // 10 DIRT
            {112, 112, 112}, // 11 STONE
            {64, 64, 255},   // 12 WATER
            {143, 119, 72},  // 13 WOOD
            {255, 252, 245}, // 14 QUARTZ
            {216, 127, 51},  // 15 COLOR_ORANGE
            {178, 76, 216},  // 16 COLOR_MAGENTA
            {102, 153, 216}, // 17 COLOR_LIGHT_BLUE
            {229, 229, 51},  // 18 COLOR_YELLOW
            {127, 204, 25},  // 19 COLOR_LIGHT_GREEN
            {242, 127, 165}, // 20 COLOR_PINK
            {76, 76, 76},    // 21 COLOR_GRAY
            {153, 153, 153}, // 22 COLOR_LIGHT_GRAY
            {76, 127, 153},  // 23 COLOR_CYAN
            {127, 63, 178},  // 24 COLOR_PURPLE
            {51, 76, 178},   // 25 COLOR_BLUE
            {102, 76, 51},   // 26 COLOR_BROWN
            {102, 127, 51},  // 27 COLOR_GREEN
            {153, 51, 51},   // 28 COLOR_RED
            {25, 25, 25},    // 29 COLOR_BLACK
            {250, 238, 77},  // 30 GOLD
            {92, 219, 213},  // 31 DIAMOND
            {74, 128, 255},  // 32 LAPIS
            {0, 217, 58},    // 33 EMERALD
            {129, 86, 49},   // 34 PODZOL
            {112, 2, 0},     // 35 NETHER
            {209, 177, 161}, // 36 TERRACOTTA_WHITE
            {159, 82, 36},   // 37 TERRACOTTA_ORANGE
            {149, 87, 108},  // 38 TERRACOTTA_MAGENTA
            {112, 108, 138}, // 39 TERRACOTTA_LIGHT_BLUE
            {186, 133, 36},  // 40 TERRACOTTA_YELLOW
            {103, 117, 53},  // 41 TERRACOTTA_LIGHT_GREEN
            {160, 77, 78},   // 42 TERRACOTTA_PINK
            {57, 41, 35},    // 43 TERRACOTTA_GRAY
            {135, 107, 98},  // 44 TERRACOTTA_LIGHT_GRAY
            {87, 92, 92},    // 45 TERRACOTTA_CYAN
            {122, 73, 88},   // 46 TERRACOTTA_PURPLE
            {76, 62, 92},    // 47 TERRACOTTA_BLUE
            {76, 50, 35},    // 48 TERRACOTTA_BROWN
            {76, 82, 42},    // 49 TERRACOTTA_GREEN
            {142, 60, 46},   // 50 TERRACOTTA_RED
            {37, 22, 16},    // 51 TERRACOTTA_BLACK
            {189, 48, 49},   // 52 CRIMSON_NYLIUM
            {148, 63, 97},   // 53 CRIMSON_STEM
            {92, 25, 29},    // 54 CRIMSON_HYPHAE
            {22, 126, 134},  // 55 WARPED_NYLIUM
            {58, 142, 140},  // 56 WARPED_STEM
            {86, 44, 62},    // 57 WARPED_HYPHAE
            {20, 180, 133},  // 58 WARPED_WART_BLOCK
    };

    private static final int[] SHADE_MULTIPLIERS = {180, 220, 255, 135};
    private static final int[] PALETTE_RGB;
    private static final byte[] PALETTE_IDS;

    static {
        int total = BASE_COLORS.length * SHADE_MULTIPLIERS.length;
        PALETTE_RGB = new int[total];
        PALETTE_IDS = new byte[total];
        int p = 0;
        for (int idx = 0; idx < BASE_COLORS.length; idx++) {
            int baseId = idx + 1;
            int[] base = BASE_COLORS[idx];
            for (int shade = 0; shade < SHADE_MULTIPLIERS.length; shade++) {
                int mult = SHADE_MULTIPLIERS[shade];
                int r = (base[0] * mult) / 255;
                int g = (base[1] * mult) / 255;
                int b = (base[2] * mult) / 255;
                PALETTE_RGB[p] = (r << 16) | (g << 8) | b;
                PALETTE_IDS[p] = (byte) (baseId * 4 + shade);
                p++;
            }
        }
    }

    private MinecraftMapColorPalette() {}

    /**
     * Maps a 24-bit RGB pixel to its closest Minecraft map color byte ID using weighted Euclidean distance.
     */
    public static byte findClosestMapColor(int rgb) {
        int r = (rgb >> 16) & 0xFF;
        int g = (rgb >> 8) & 0xFF;
        int b = rgb & 0xFF;

        // Fast-path exact pure white & near-black QR modules for razor-sharp contrast
        if (r >= 245 && g >= 245 && b >= 245) {
            return (byte) (8 * 4 + 2); // SNOW BRIGHT (255,255,255)
        }
        if (r <= 24 && g <= 24 && b <= 24) {
            return (byte) (29 * 4 + 3); // COLOR_BLACK LOW (13,13,13)
        }

        int bestIdx = 0;
        long bestDist = Long.MAX_VALUE;
        for (int i = 0; i < PALETTE_RGB.length; i++) {
            int prgb = PALETTE_RGB[i];
            int dr = r - ((prgb >> 16) & 0xFF);
            int dg = g - ((prgb >> 8) & 0xFF);
            int db = b - (prgb & 0xFF);
            long dist = 2L * dr * dr + 4L * dg * dg + 3L * db * db;
            if (dist < bestDist) {
                bestDist = dist;
                bestIdx = i;
            }
        }
        return PALETTE_IDS[bestIdx];
    }
}

package dev.serverdev.vision.core.visibility;

/**
 * Tuning knobs for the visibility computation.
 *
 * @param revealRadius    maximum distance (blocks) a ray may reveal
 * @param nearRadius      radius of the flood-fill that guarantees the player's
 *                        own tunnel / immediate surroundings are walkable
 * @param dilationRadius  radius around the eye where sampled air is expanded to
 *                        the full tunnel cross-section
 * @param rayCount        number of spherical directions sampled per update
 * @param surfaceLayers   number of blocks from the top of each column that are
 *                        always kept real (minimap / landscape protection)
 * @param maxComputeMillis soft budget for one player update
 */
public record VisibilitySettings(double revealRadius, double nearRadius, double dilationRadius,
                                 int rayCount, int surfaceLayers, long maxComputeMillis) {
    public VisibilitySettings {
        if (revealRadius < 8.0) {
            revealRadius = 8.0;
        }
        if (nearRadius < 1.0) {
            nearRadius = 1.0;
        }
        if (dilationRadius < 2.0) {
            dilationRadius = 2.0;
        }
        if (dilationRadius > revealRadius) {
            dilationRadius = revealRadius;
        }
        if (rayCount < 16) {
            rayCount = 16;
        }
        if (surfaceLayers < 0) {
            surfaceLayers = 0;
        }
        if (maxComputeMillis < 1) {
            maxComputeMillis = 1;
        }
    }
}
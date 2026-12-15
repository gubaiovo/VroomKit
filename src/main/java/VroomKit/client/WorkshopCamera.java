package VroomKit.client;

/** Angles for the preview only. The plan and the part being placed never rotate with the camera. */
record WorkshopCamera(float yaw, float pitch, float zoom) {
    static final WorkshopCamera HOME = new WorkshopCamera(32, 28, 1);

    static final WorkshopCamera PLAN = new WorkshopCamera(0, 90, 1);

    WorkshopCamera drag(double dx, double dy) {
        // The model is drawn with -yaw. Move its near face with the pointer.
        float nextYaw = (float) ((yaw - dx * .85) % 360);
        float nextPitch = Math.clamp((float) (pitch + dy * .55), 8, 90);
        return new WorkshopCamera(nextYaw, nextPitch, zoom);
    }

    WorkshopCamera scroll(double steps) {
        return new WorkshopCamera(yaw, pitch, Math.clamp((float) (zoom + steps * .1), .65f, 1.45f));
    }
}

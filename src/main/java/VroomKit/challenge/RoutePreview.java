package VroomKit.challenge;

/** Legacy catalog preview accepts only the flat road format, using the shared strict validator. */
public record RoutePreview(String title, Track track) {
    public static final int MAX_BYTES = LocalWork.MAX_BYTES;

    public static RoutePreview read(String document) {
        var work = LocalWork.read(document);
        if (!(work.design() instanceof LocalWork.Road road)) throw new IllegalArgumentException("Not a road");
        return new RoutePreview(work.title(), road.track());
    }
}

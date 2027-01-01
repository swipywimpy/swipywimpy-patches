package app.m3e.extension;

import android.content.res.Resources;

/**
 * Names that come from the server in the language of the account's store, no matter which language the app is in. These
 * are replaced by the same words in the language of the app. They are Apple's own.
 */
@SuppressWarnings("unused")
public final class Names {
    /** What the server calls the playlist with the favorites. Some pages only know it by that. */
    private static volatile String favorites;

    private static final ThreadLocal<Boolean> IS_FAVORITES = new ThreadLocal<>();

    private Names() {
    }

    /** Called before the function below. Names are also read in the background. */
    public static void isFavorites(boolean value) {
        IS_FAVORITES.set(value);
    }

    public static String item(String name) {
        return playlist(name, Boolean.TRUE.equals(IS_FAVORITES.get()));
    }

    public static String playlist(String name, boolean isFavorites) {
        if (isFavorites && name != null) favorites = name;
        return shown(name);
    }

    public static String shown(String name) {
        return name != null && name.equals(favorites) ? translated("m3e_favorite_songs", name) : name;
    }

    public static String transferTitle(String name) {
        return translated("m3e_transfer_title", name);
    }

    public static String transferSummary(String name) {
        return translated("m3e_transfer_summary", name);
    }

    /** Nothing stays nothing, and a language without a translation keeps what the server sent. */
    private static String translated(String resource, String name) {
        if (name == null || name.isEmpty()) return name;
        try {
            Resources resources = M3E.resources();
            if (resources == null) return name;
            int id = resources.getIdentifier(resource, "string", M3E.app());
            String own = id == 0 ? "" : resources.getString(id);
            return own.isEmpty() ? name : own;
        } catch (Resources.NotFoundException e) {
            return name;
        }
    }
}

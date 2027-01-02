package app.m3e.extension;

import android.graphics.PorterDuff;
import android.widget.ImageView;

import java.util.List;
import java.util.Map;
import java.util.concurrent.ConcurrentHashMap;

/** The widgets of the home screen, which the app makes with Jetpack Glance. Used on several threads. */
@SuppressWarnings("unused")
public final class Widgets {
    /** The height of the playback buttons, and the space at both sides of them. */
    private static final float BUTTON = 40, START = 8, END = 12;
    /** Rows of a list: the space beside them and between two of them, which the app has as 6 and 0. */
    private static final float SIDE = 2, GAP = 2;
    /** Pictures of the app, and our own with the colors of Material. */
    private static final String[][] PICTURES = {
            {"ic_nowplaying_mp_rewind_widget", "icon_previous"}, {"ic_nowplaying_mp_rewind_inactive_widget", "icon_previous_off"},
            {"ic_nowplaying_mp_fforward_widget", "icon_next"}, {"ic_nowplaying_mp_fforward_inactive_widget", "icon_next_off"},
            {"ic_nowplaying_mp_rewind30_widget", "icon_back"}, {"ic_nowplaying_mp_fforward30_widget", "icon_ahead"},
            {"ic_nowplaying_mp_play_widget", "icon_play"}, {"ic_nowplaying_mp_pause_widget", "icon_pause"},
            {"ic_nowplaying_mp_stop_widget", "icon_stop"}, {"appwidget_ellipse_play", "row_play"}, {"appwidget_ellipse_play_fillable", "row_play"},
            {"appwidget_ellipse_pause_fillable", "row_pause"}, {"appwidget_pill_play", "pill_play"}, {"appwidget_pill_pause", "pill_pause"},
            {"appwidget_listening_activity_platter", "pill"}, {"ic_widgets_appicon_note", "app"}, {"appwidget_shield", "none"},
            {"widget_shield_player", "none"}, {"widget_shield_player_landscape", "none"},
    };
    private static final String[] SHAPES = {"start", "end", "play", "pause", "first", "middle", "last", "only"};

    private static final Map<String, Integer> IDS = new ConcurrentHashMap<>();
    /** Where a row is in its list. The app makes them without knowing that. */
    private static final Map<Integer, String> PLACES = new ConcurrentHashMap<>();

    private Widgets() {
    }

    // The patch fills these in, because the names are obfuscated.

    /** Whether the widgets have the colors of the wallpaper, which is a setting of the app. */
    static boolean usesTheme() {
        return true;
    }

    static Object image(int resource) {
        return null;
    }

    /** The number of a picture from "image". */
    static int resource(Object image) {
        return 0;
    }

    /** The picture of a background. */
    static Object picture(Object background) {
        return null;
    }

    static Object background(Object modifier, Object image) {
        return modifier;
    }

    static Object width(Object modifier, float dp) {
        return modifier;
    }

    static Object height(Object modifier, float dp) {
        return modifier;
    }

    static Object padding(Object modifier, float start, float top, float end, float bottom) {
        return modifier;
    }

    /** Takes a share of what is left in a row. */
    static Object weight(Object row, Object modifier) {
        return modifier;
    }

    static float textSize(Object style) {
        return 0;
    }

    /** The weight of a style, or null. */
    static Object textWeight(Object style) {
        return null;
    }

    static int weightNumber(Object weight) {
        return 0;
    }

    /** The same style with another size, which is a number with a unit, and another weight. */
    static Object text(Object style, long size, int weight) {
        return style;
    }

    /** The number of any picture, or 0 if it does not come from the resources. */
    private static int number(Object image) {
        return image != null && image.getClass() == image(0).getClass() ? resource(image) : 0;
    }

    private static int drawable(String name) {
        Integer id = IDS.get(name);
        if (id == null) IDS.put(name, id = M3E.resources().getIdentifier(name, "drawable", M3E.app()));
        return id;
    }

    /** One of ours. Without the colors of the wallpaper, they are white and the app colors them. */
    private static int ours(String name) {
        return ours(name, !usesTheme());
    }

    private static int ours(String name, boolean plain) {
        return drawable("m3e_widget_" + name + (plain && !name.equals("none") ? "_plain" : ""));
    }

    /** The name of ours for a picture of the app, or null. */
    private static String name(int id) {
        for (String[] picture : PICTURES) {
            if (drawable(picture[0]) == id) return picture[1];
        }
        return null;
    }

    /** What to draw in place of a picture of the app, or 0. */
    private static int replacement(Object image) {
        int id = number(image);
        String name = id == 0 ? null : name(id);
        return name == null ? 0 : ours(name);
    }

    /** Called for every picture of a widget, and for every background. */
    public static Object draw(Object image) {
        int id = replacement(image);
        return id == 0 ? image : image(id);
    }

    public static Object tint(Object image, String description, Object modifier, int scale, Object tint) {
        return usesTheme() && replacement(image) != 0 ? null : tint;
    }

    public static Object tint(Object image, Object tint) {
        return usesTheme() && replacement(image) != 0 ? null : tint;
    }

    /** What shows that something is pressed: in the shape of its background. */
    public static int press(Object background, int resource) {
        int id = background == null ? 0 : number(picture(background));
        if (id == 0) return resource;
        for (String shape : SHAPES) {
            if (drawable("m3e_widget_" + shape) == id || drawable("m3e_widget_" + shape + "_plain") == id) {
                return drawable("m3e_widget_" + shape + "_press");
            }
        }
        return resource;
    }

    private static Object shape(Object modifier, String name) {
        int id = ours(name);
        return id == 0 ? modifier : background(modifier, image(id));
    }

    // The playback buttons are one group, like those of the large player.

    public static Object buttons(Object modifier) {
        return padding(modifier, START, 0, END, 0);
    }

    public static Object previous(Object row, Object modifier) {
        return shape(weight(row, height(modifier, BUTTON)), "start");
    }

    public static Object play(Object row, Object modifier, boolean playing) {
        return shape(weight(row, height(modifier, BUTTON)), playing ? "pause" : "play");
    }

    public static Object next(Object row, Object modifier) {
        return shape(weight(row, height(modifier, BUTTON)), "end");
    }

    /** The app has two spaces between two buttons. */
    public static Object gap(Object modifier) {
        return width(modifier, 1);
    }

    public static Object none(Object modifier) {
        return width(modifier, 0);
    }

    public static Object same(Object modifier) {
        return modifier;
    }

    // Rows of a list are connected cards.

    public static void list(List<?> items) {
        if (items == null) return;
        if (PLACES.size() > 1000) PLACES.clear();
        int last = items.size() - 1;
        for (int i = 0; i <= last; i++) {
            PLACES.put(System.identityHashCode(items.get(i)), last == 0 ? "only" : i == 0 ? "first" : i == last ? "last" : "middle");
        }
    }

    public static Object row(Object modifier, Object item) {
        String place = PLACES.get(System.identityHashCode(item));
        return shape(modifier, place == null ? "only" : place);
    }

    /** The space between the play button and the end of its card. */
    public static Object cardSpace(Object modifier) {
        return padding(modifier, 0, 0, 10, 0);
    }

    public static Object rowSpace(Object modifier) {
        return padding(modifier, SIDE, 0, SIDE, GAP);
    }

    /** How round a cover is. Small ones in Material are less round than large ones. */
    public static float corner(float size) {
        return size < 64 ? 10 : 16;
    }

    private static Object resize(Object style, float size, int weight) {
        // A size in sp is this and an ordinary float.
        return text(style, 0x100000000L | Float.floatToRawIntBits(size) & 0xFFFFFFFFL, weight);
    }

    /** The sizes of Apple become those of the type scale of Material. */
    public static Object scale(Object style) {
        Object heavy = textWeight(style);
        int weight = heavy == null ? 400 : weightNumber(heavy);
        switch (Math.round(textSize(style))) {
            case 17:
                return resize(style, 16, weight);
            case 15:
                return resize(style, weight >= 500 ? 16 : 14, weight);
            case 13:
                return resize(style, weight >= 500 ? 14 : 12, weight);
            default:
                return style;
        }
    }

    /** The name of the song. In the smallest widgets the app has a smaller size. */
    public static Object title(Object style) {
        return resize(style, textSize(style) < 12 ? 14 : 16, 500);
    }

    public static Object artist(Object style) {
        return resize(style, textSize(style) < 12 ? 12 : 14, 400);
    }

    // The preview in the setup screens, which follows the switch there and not what is saved.

    /** An icon or a button. Without the colors of the wallpaper, the color is white. */
    public static void preview(ImageView view, int picture, int color) {
        boolean plain = (color & 0xFFFFFF) == 0xFFFFFF;
        String name = name(picture);
        String shape = name == null ? null : name.equals("icon_previous") ? "start" : name.equals("icon_next") ? "end" : name.equals("icon_play") ? "play" : null;
        if (shape != null) {
            view.setBackgroundResource(ours(shape, plain));
            view.setScaleType(ImageView.ScaleType.CENTER);
        }
        int ours = name == null ? 0 : ours(name, plain);
        view.setImageResource(ours == 0 ? picture : ours);
        if (ours == 0) view.setColorFilter(color, PorterDuff.Mode.SRC_IN);
        else view.clearColorFilter();
    }

    /** A picture of nothing. */
    public static int nothing() {
        return drawable("m3e_widget_none");
    }

    /** The color of a card. The background of the widget is only given with the colors of the wallpaper. */
    public static long previewRow(Object background) {
        return background == null ? 0x14FFFFFFL << 32 : M3E.composeColor("m3e_widget_row");
    }

    public static long previewPill(long color, float alpha) {
        boolean plain = (color >>> 32 & 0xFFFFFF) == 0xFFFFFF;
        return plain ? 0x33FFFFFFL << 32 : M3E.composeColor("m3e_secondary_container");
    }

    /** The corners of rows that are connected, in dp: large at the ends of a list. */
    public static float corner(boolean end) {
        return end ? 20 : 5;
    }
}

package app.m3e.extension;

import android.content.res.Resources;
import android.graphics.drawable.Drawable;
import android.graphics.drawable.DrawableWrapper;
import android.util.AttributeSet;

import org.xmlpull.v1.XmlPullParser;

/** The icon of a toggle button that is on. The app only changes the icon, so this is how the button notices. */
public final class OnIcon extends DrawableWrapper {
    public OnIcon() {
        super((Drawable) null);
    }

    @Override
    public void inflate(Resources resources, XmlPullParser parser, AttributeSet attrs, Resources.Theme theme) {
        int id = attrs.getAttributeResourceValue("http://schemas.android.com/apk/res/android", "drawable", 0);
        setDrawable(resources.getDrawable(id, theme));
    }
}

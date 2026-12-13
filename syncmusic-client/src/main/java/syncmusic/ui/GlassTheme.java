package syncmusic.ui;

/** Palette and fixed glass/blur values; no playback or network dependencies. */
public enum GlassTheme {
    MIDNIGHT("Midnight Glass", "#10182B", "#344777", "#183D53", "#37305B", true, .48, 56),
    LAVENDER("Lavender Glass", "#746C91", "#A49AC4", "#B6A7CE", "#807A9F", false, .72, 48),
    SUNSET("Sunset Glass", "#B69A9D", "#DFC0B3", "#C49FB5", "#A88EA8", false, .64, 52),
    OCEAN("Ocean Glass", "#597D96", "#8FB8CD", "#76A6B5", "#A7BBD6", false, .72, 48),
    AURORA("Aurora Glass", "#76A6A5", "#A3C6C0", "#8AAFC5", "#B7C4DC", false, .64, 56),
    PEARL("Pearl Glass", "#D5DCE7", "#EBEDF4", "#C8C7D9", "#E6DCE5", false, .64, 40);
    public final String title, base, blue, teal, violet;
    public final boolean dark;
    public final double panelOpacity, blur;

    GlassTheme(
            String title,
            String base,
            String blue,
            String teal,
            String violet,
            boolean dark,
            double panelOpacity,
            double blur) {
        this.title = title;
        this.base = base;
        this.blue = blue;
        this.teal = teal;
        this.violet = violet;
        this.dark = dark;
        this.panelOpacity = panelOpacity;
        this.blur = blur;
    }

    public String tokens() {
        String panel =
                dark
                        ? "rgba(27,45,70," + panelOpacity + ")"
                        : "rgba(249,251,255," + panelOpacity + ")";
        return "-sm-background:"
                + base
                + ";-sm-ink:"
                + (dark ? "#F4F7FF" : "#17283F")
                + ";-sm-muted:"
                + (dark ? "#B9CBE4" : "#20344F")
                + ";-sm-panel:"
                + panel
                + ";-sm-solid:"
                + (dark ? "#1C2B46" : "#EDF2FA")
                + ";-sm-popup:"
                + (dark ? "rgba(28,43,70,.96)" : "rgba(237,242,250,.96)")
                + ";-sm-hover:"
                + (dark ? "rgba(159,190,240,.16)" : "rgba(40,70,115,.10)")
                + ";-sm-selected:"
                + (dark ? "rgba(151,185,237,.24)" : "rgba(55,95,150,.18)")
                + ";-sm-border:"
                + (dark ? "rgba(185,212,245,.25)" : "rgba(34,63,99,.24)")
                + ";-sm-accent:#AACBFF;-sm-on-accent:#142B49;-sm-focus:"
                + (dark ? "#AACBFF" : "#315D94")
                + ";-sm-track:"
                + (dark ? "#64728D" : "#8292A9")
                + ";-sm-overlay:"
                + (dark ? "#18243C" : "#E4EAF4")
                + ";-sm-auth-mid:"
                + (dark ? "#292D4C" : blue)
                + ";-sm-auth-input:"
                + (dark ? "#30334B" : "#F0F1F7")
                + ";";
    }

    public static GlassTheme parse(String value) {
        try {
            return valueOf(value);
        } catch (Exception e) {
            return MIDNIGHT;
        }
    }

    @Override
    public String toString() {
        return title;
    }
}

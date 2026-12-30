package com.feurstagram.extension;

import android.content.Context;
import android.graphics.Typeface;
import android.graphics.drawable.GradientDrawable;
import android.text.TextUtils;
import android.view.Gravity;
import android.view.View;
import android.view.ViewGroup;
import android.widget.FrameLayout;
import android.widget.HorizontalScrollView;
import android.widget.LinearLayout;
import android.widget.ScrollView;
import android.widget.TextView;
import android.widget.Toast;

/**
 * The screen the decoy PIN opens: a small, made-up wallpaper community forum
 * that fits the "Background Changer" name. Everything is local and static; no
 * screen leads into the real app.
 */
final class DecoyForum extends FrameLayout {

    private static final String SITE = "Backdrop Community";

    private static final int BG = 0xFFF3F4F6;
    private static final int CARD = 0xFFFFFFFF;
    private static final int TEXT = 0xFF111827;
    private static final int TEXT_DIM = 0xFF6B7280;
    private static final int ACCENT = 0xFF4F46E5;
    private static final int LINE = 0xFFE5E7EB;

    private static final String[] CATEGORIES = {"All", "AMOLED", "Nature", "Minimal", "Space", "Setups", "Help"};

    /** title, category, author, time, replies, views, wallpaper colours (0 = none), posts (author|time|text). */
    private static final Object[][] THREADS = {
        {"Pure black AMOLED walls that actually save battery?", "AMOLED", "nightowl_92", "2h", 48, "3.1k",
            new int[] {0xFF000000, 0xFF1F2937},
            new String[] {
                "nightowl_92|2h|Switched to a true #000000 wallpaper last week and my screen-on time went up maybe 20 minutes. Anyone measured this properly?",
                "pixelpusher|2h|It only matters on OLED. Black pixels are just off, so the more black the better. Dark grey doesn't count.",
                "moonlit|1h|I use a full moon shot on black, best of both worlds. Looks great with dark mode too.",
                "nightowl_92|58m|@moonlit post it! Would love a link.",
            }},
        {"Share your home screen setup — December 2026", "Setups", "mod_sasha", "5h", 212, "18k",
            new int[] {0xFF0EA5E9, 0xFF6366F1},
            new String[] {
                "mod_sasha|5h|Monthly thread! Post a screenshot, your launcher, icon pack and where the wallpaper is from. Be nice in the comments.",
                "liv.design|4h|Nova + Lines icon pack + a soft blue gradient I made myself. Keeping it minimal this month.",
                "kerem_a|3h|Stock launcher, themed icons on, aurora wallpaper. Simple but I love it.",
                "dune_rider|1h|First time posting. Desert sunset wall from the Nature thread + no widgets at all.",
            }},
        {"Best apps to change wallpaper automatically every day?", "Help", "tom_r", "8h", 37, "2.4k", null,
            new String[] {
                "tom_r|8h|Looking for something that rotates through a folder of my own photos at midnight. No ads ideally.",
                "pixelpusher|7h|Most launchers can't do it on their own. A changer app with a daily schedule is the easiest way.",
                "anna_k|6h|Make sure you exclude it from battery optimisation or it will skip days.",
            }},
        {"Mountain fog collection (4K, 40 images)", "Nature", "alpine.lens", "1d", 96, "9.8k",
            new int[] {0xFF64748B, 0xFFCBD5E1},
            new String[] {
                "alpine.lens|1d|Shot these in the Dolomites in October. All 4K, free for personal use. Enjoy!",
                "mira|1d|Number 12 is unreal. Using it on my lock screen now.",
                "kerem_a|20h|Do you have any in portrait crop? Tablet users would appreciate it.",
            }},
        {"Minimal gradients pack v3 is out", "Minimal", "liv.design", "1d", 64, "7.2k",
            new int[] {0xFFF472B6, 0xFFFB923C},
            new String[] {
                "liv.design|1d|30 new gradients, all tuned to look good behind white and black icons. Download link in my profile.",
                "sam_o|1d|The peach one is perfect. Thank you for keeping these free.",
            }},
        {"Why does my wallpaper look blurry after setting it?", "Help", "jules", "2d", 22, "1.9k", null,
            new String[] {
                "jules|2d|Image is 4K but on the home screen it looks soft. Phone is a mid-range Android.",
                "pixelpusher|2d|Some launchers scale for the parallax scroll. Turn off \"wallpaper scrolling\" and set it again.",
                "jules|2d|That fixed it, thanks!",
            }},
        {"Night sky / astrophotography thread", "Space", "starfield", "3d", 151, "14k",
            new int[] {0xFF0F172A, 0xFF312E81},
            new String[] {
                "starfield|3d|Post your own night sky shots only, no renders please. Moon, Milky Way, star trails all welcome.",
                "moonlit|3d|Full moon through a cheap telescope and my phone. Not perfect but I'm proud of it.",
                "orion_b|2d|Milky Way core from a dark site, 20s exposure on a tripod.",
            }},
        {"Forum rules — read before posting", "Help", "mod_sasha", "Pinned", 0, "41k", null,
            new String[] {
                "mod_sasha|Pinned|1. Credit the artist. 2. No AI images in the photography threads. 3. Personal use only unless stated. 4. Be kind.",
            }},
    };

    private final ScrollView scroll;
    private final LinearLayout content;
    private String filter = "All";
    private boolean inThread;

    DecoyForum(Context context) {
        super(context);
        setBackgroundColor(BG);
        LinearLayout page = new LinearLayout(context);
        page.setOrientation(LinearLayout.VERTICAL);
        page.addView(topBar(), new LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, dp(56)));
        scroll = new ScrollView(context);
        content = new LinearLayout(context);
        content.setOrientation(LinearLayout.VERTICAL);
        content.setPadding(0, 0, 0, dp(24));
        scroll.addView(content);
        page.addView(scroll, new LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, 0, 1f));
        addView(page);
        showList();
    }

    /** Back inside the forum: from a thread to the list. False when already on the list. */
    boolean back() {
        if (!inThread) return false;
        showList();
        return true;
    }

    private View topBar() {
        LinearLayout bar = new LinearLayout(getContext());
        bar.setOrientation(LinearLayout.HORIZONTAL);
        bar.setGravity(Gravity.CENTER_VERTICAL);
        bar.setPadding(dp(16), 0, dp(12), 0);
        bar.setBackgroundColor(CARD);

        TextView logo = new TextView(getContext());
        logo.setText("◐");
        logo.setTextColor(ACCENT);
        logo.setTextSize(22);
        bar.addView(logo);

        TextView name = text(SITE, 18, TEXT, true);
        name.setPadding(dp(10), 0, 0, 0);
        bar.addView(name, new LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f));

        TextView search = text("⌕", 22, TEXT_DIM, false);
        search.setPadding(dp(12), dp(8), dp(12), dp(8));
        search.setOnClickListener(v -> toast("Search is available for members only"));
        bar.addView(search);

        TextView login = text("Log in", 14, ACCENT, true);
        login.setPadding(dp(8), dp(8), dp(4), dp(8));
        login.setOnClickListener(v -> toast("Sign-ups are closed for maintenance"));
        bar.addView(login);
        return bar;
    }

    private void showList() {
        inThread = false;
        content.removeAllViews();

        LinearLayout hero = new LinearLayout(getContext());
        hero.setOrientation(LinearLayout.VERTICAL);
        hero.setPadding(dp(16), dp(20), dp(16), dp(12));
        hero.addView(text("Wallpapers, home screens & setups", 20, TEXT, true));
        TextView sub = text("24,318 members · 1,204 online", 13, TEXT_DIM, false);
        sub.setPadding(0, dp(4), 0, 0);
        hero.addView(sub);
        content.addView(hero);

        HorizontalScrollView chipsScroll = new HorizontalScrollView(getContext());
        chipsScroll.setHorizontalScrollBarEnabled(false);
        LinearLayout chips = new LinearLayout(getContext());
        chips.setPadding(dp(12), 0, dp(12), dp(8));
        for (String category : CATEGORIES) {
            boolean selected = category.equals(filter);
            TextView chip = text(category, 14, selected ? 0xFFFFFFFF : TEXT, true);
            chip.setPadding(dp(14), dp(7), dp(14), dp(7));
            chip.setBackground(rounded(selected ? ACCENT : CARD, 100, selected ? 0 : LINE));
            LinearLayout.LayoutParams lp = new LinearLayout.LayoutParams(
                    ViewGroup.LayoutParams.WRAP_CONTENT, ViewGroup.LayoutParams.WRAP_CONTENT);
            lp.setMargins(dp(4), 0, dp(4), 0);
            chip.setOnClickListener(v -> {
                filter = category;
                showList();
            });
            chips.addView(chip, lp);
        }
        chipsScroll.addView(chips);
        content.addView(chipsScroll);

        for (int i = 0; i < THREADS.length; i++) {
            Object[] t = THREADS[i];
            if (!filter.equals("All") && !filter.equals(t[1])) continue;
            content.addView(threadCard(i, t));
        }

        TextView footer = text("© 2026 " + SITE + " · Terms · Privacy", 12, TEXT_DIM, false);
        footer.setGravity(Gravity.CENTER);
        footer.setPadding(0, dp(20), 0, 0);
        content.addView(footer, new LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT,
                ViewGroup.LayoutParams.WRAP_CONTENT));
        scroll.scrollTo(0, 0);
    }

    private View threadCard(int index, Object[] t) {
        LinearLayout card = new LinearLayout(getContext());
        card.setOrientation(LinearLayout.HORIZONTAL);
        card.setPadding(dp(14), dp(14), dp(14), dp(14));
        card.setBackground(rounded(CARD, 16, LINE));
        LinearLayout.LayoutParams lp = new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT);
        lp.setMargins(dp(12), dp(6), dp(12), dp(6));
        card.setLayoutParams(lp);

        int[] colors = (int[]) t[6];
        if (colors != null) {
            View thumb = new View(getContext());
            thumb.setBackground(gradient(colors, 10));
            LinearLayout.LayoutParams tlp = new LinearLayout.LayoutParams(dp(56), dp(56));
            tlp.rightMargin = dp(12);
            card.addView(thumb, tlp);
        }

        LinearLayout text = new LinearLayout(getContext());
        text.setOrientation(LinearLayout.VERTICAL);
        TextView title = text((String) t[0], 16, TEXT, true);
        title.setMaxLines(2);
        title.setEllipsize(TextUtils.TruncateAt.END);
        text.addView(title);
        TextView meta = text(t[1] + " · " + t[2] + " · " + t[3], 13, TEXT_DIM, false);
        meta.setPadding(0, dp(4), 0, 0);
        text.addView(meta);
        TextView stats = text("💬 " + t[4] + "   👁 " + t[5], 13, TEXT_DIM, false);
        stats.setPadding(0, dp(6), 0, 0);
        text.addView(stats);
        card.addView(text, new LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f));

        card.setOnClickListener(v -> showThread(index));
        return card;
    }

    private void showThread(int index) {
        inThread = true;
        content.removeAllViews();
        Object[] t = THREADS[index];

        TextView back = text("‹  All threads", 15, ACCENT, true);
        back.setPadding(dp(16), dp(14), dp(16), dp(6));
        back.setOnClickListener(v -> showList());
        content.addView(back);

        TextView title = text((String) t[0], 20, TEXT, true);
        title.setPadding(dp(16), dp(4), dp(16), dp(4));
        content.addView(title);
        TextView meta = text(t[1] + " · " + t[5] + " views", 13, TEXT_DIM, false);
        meta.setPadding(dp(16), 0, dp(16), dp(8));
        content.addView(meta);

        int[] colors = (int[]) t[6];
        String[] posts = (String[]) t[7];
        for (int i = 0; i < posts.length; i++) {
            String[] p = posts[i].split("\\|", 3);
            LinearLayout post = new LinearLayout(getContext());
            post.setOrientation(LinearLayout.VERTICAL);
            post.setPadding(dp(14), dp(12), dp(14), dp(14));
            post.setBackground(rounded(CARD, 14, LINE));
            LinearLayout.LayoutParams lp = new LinearLayout.LayoutParams(
                    ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT);
            lp.setMargins(dp(12), dp(6), dp(12), dp(6));

            LinearLayout head = new LinearLayout(getContext());
            head.setGravity(Gravity.CENTER_VERTICAL);
            TextView avatar = text(p[0].substring(0, 1).toUpperCase(), 14, 0xFFFFFFFF, true);
            avatar.setGravity(Gravity.CENTER);
            avatar.setBackground(rounded(avatarColor(p[0]), 100, 0));
            head.addView(avatar, new LinearLayout.LayoutParams(dp(30), dp(30)));
            TextView who = text(p[0] + (i == 0 ? "  · OP" : ""), 14, TEXT, true);
            who.setPadding(dp(10), 0, 0, 0);
            head.addView(who, new LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f));
            head.addView(text(p[1], 12, TEXT_DIM, false));
            post.addView(head);

            TextView body = text(p[2], 15, TEXT, false);
            body.setLineSpacing(0, 1.2f);
            body.setPadding(0, dp(10), 0, 0);
            post.addView(body);

            if (i == 0 && colors != null) {
                View image = new View(getContext());
                image.setBackground(gradient(colors, 12));
                LinearLayout.LayoutParams ilp = new LinearLayout.LayoutParams(
                        ViewGroup.LayoutParams.MATCH_PARENT, dp(180));
                ilp.topMargin = dp(12);
                post.addView(image, ilp);
            }

            TextView actions = text("▲ " + (12 + (index * 7 + i * 13) % 90) + "     Reply     Share", 13, TEXT_DIM, false);
            actions.setPadding(0, dp(12), 0, 0);
            actions.setOnClickListener(v -> toast("Log in to reply"));
            post.addView(actions);
            content.addView(post, lp);
        }

        TextView reply = text("Log in to join the discussion", 15, 0xFFFFFFFF, true);
        reply.setGravity(Gravity.CENTER);
        reply.setPadding(0, dp(14), 0, dp(14));
        reply.setBackground(rounded(ACCENT, 100, 0));
        reply.setOnClickListener(v -> toast("Sign-ups are closed for maintenance"));
        LinearLayout.LayoutParams rlp = new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT);
        rlp.setMargins(dp(16), dp(16), dp(16), 0);
        content.addView(reply, rlp);
        scroll.scrollTo(0, 0);
    }

    private TextView text(String value, float size, int color, boolean bold) {
        TextView view = new TextView(getContext());
        view.setText(value);
        view.setTextSize(size);
        view.setTextColor(color);
        if (bold) view.setTypeface(Typeface.create("sans-serif-medium", Typeface.NORMAL));
        return view;
    }

    private GradientDrawable rounded(int color, float radiusDp, int stroke) {
        GradientDrawable shape = new GradientDrawable();
        shape.setColor(color);
        shape.setCornerRadius(dp(radiusDp));
        if (stroke != 0) shape.setStroke(dp(1), stroke);
        return shape;
    }

    private GradientDrawable gradient(int[] colors, float radiusDp) {
        GradientDrawable shape = new GradientDrawable(GradientDrawable.Orientation.TL_BR, colors);
        shape.setCornerRadius(dp(radiusDp));
        return shape;
    }

    private static int avatarColor(String name) {
        int[] palette = {0xFF4F46E5, 0xFF0EA5E9, 0xFF10B981, 0xFFF59E0B, 0xFFEF4444, 0xFF8B5CF6, 0xFFEC4899};
        return palette[Math.abs(name.hashCode()) % palette.length];
    }

    private void toast(String message) {
        Toast.makeText(getContext(), message, Toast.LENGTH_SHORT).show();
    }

    private int dp(float value) {
        return Settings.dp(getContext(), value);
    }
}

package br.com.forjaapk;

import android.content.Context;
import android.content.res.ColorStateList;
import android.graphics.Color;
import android.graphics.Typeface;
import android.graphics.drawable.GradientDrawable;
import android.graphics.drawable.RippleDrawable;
import android.text.InputType;
import android.view.Gravity;
import android.view.View;
import android.view.ViewGroup;
import android.widget.ArrayAdapter;
import android.widget.Button;
import android.widget.CheckBox;
import android.widget.SeekBar;
import android.widget.Spinner;
import android.widget.EditText;
import android.widget.LinearLayout;
import android.widget.Switch;
import android.widget.TextView;

/** Paleta e componentes da Forja de APK (violeta + turquesa + âmbar). */
final class Ui {

    static final int BG = 0xFFF4F1FF;
    static final int CARD = 0xFFFFFFFF;
    static final int INK = 0xFF17122B;
    static final int MUTED = 0xFF6B6580;
    static final int PRIMARY = 0xFF5B3DF5;
    static final int PRIMARY_DARK = 0xFF4529C9;
    static final int TEAL = 0xFF00B8A9;
    static final int AMBER = 0xFFFFB020;
    static final int CORAL = 0xFFFF6B6B;
    static final int LINE = 0xFFE6E0F5;
    static final int CHIP_BG = 0xFFECE7FF;
    static final int ERROR = 0xFFD64545;
    static final int SUCCESS = 0xFF1E9E6A;

    static final int[] PALETTE = {
            0xFF5B3DF5, 0xFF00B8A9, 0xFFFF6B6B, 0xFFFFB020,
            0xFF2D9CDB, 0xFFEB4D8B, 0xFF27AE60, 0xFF23203A
    };

    private Ui() {}

    static int dp(Context ctx, int value) {
        return Math.round(value * ctx.getResources().getDisplayMetrics().density);
    }

    static GradientDrawable rounded(int color, float radiusDp, Context ctx) {
        GradientDrawable drawable = new GradientDrawable();
        drawable.setColor(color);
        drawable.setCornerRadius(dp(ctx, Math.round(radiusDp)));
        return drawable;
    }

    static GradientDrawable roundedStroke(int color, int strokeColor, float radiusDp, Context ctx) {
        GradientDrawable drawable = rounded(color, radiusDp, ctx);
        drawable.setStroke(dp(ctx, 1), strokeColor);
        return drawable;
    }

    static GradientDrawable heroGradient(Context ctx) {
        GradientDrawable drawable = new GradientDrawable(
                GradientDrawable.Orientation.TL_BR,
                new int[]{PRIMARY, 0xFF7A4DFF, TEAL});
        drawable.setCornerRadius(dp(ctx, 24));
        return drawable;
    }

    static TextView text(Context ctx, String value, float sizeSp, int color, boolean bold) {
        TextView view = new TextView(ctx);
        view.setText(value);
        view.setTextSize(sizeSp);
        view.setTextColor(color);
        if (bold) view.setTypeface(Typeface.DEFAULT_BOLD);
        view.setLineSpacing(0, 1.12f);
        return view;
    }

    static LinearLayout column(Context ctx) {
        LinearLayout layout = new LinearLayout(ctx);
        layout.setOrientation(LinearLayout.VERTICAL);
        return layout;
    }

    static LinearLayout row(Context ctx) {
        LinearLayout layout = new LinearLayout(ctx);
        layout.setOrientation(LinearLayout.HORIZONTAL);
        layout.setGravity(Gravity.CENTER_VERTICAL);
        return layout;
    }

    static LinearLayout card(Context ctx) {
        LinearLayout layout = column(ctx);
        layout.setBackground(roundedStroke(CARD, LINE, 18, ctx));
        layout.setPadding(dp(ctx, 16), dp(ctx, 16), dp(ctx, 16), dp(ctx, 16));
        layout.setElevation(dp(ctx, 1));
        return layout;
    }

    static Button button(Context ctx, String label, int bg, int fg) {
        Button button = new Button(ctx);
        button.setText(label);
        button.setTextColor(fg);
        button.setTextSize(15);
        button.setTypeface(Typeface.DEFAULT_BOLD);
        button.setAllCaps(false);
        button.setStateListAnimator(null);
        GradientDrawable shape = rounded(bg, 14, ctx);
        button.setBackground(new RippleDrawable(
                ColorStateList.valueOf(0x33FFFFFF), shape, null));
        button.setPadding(dp(ctx, 18), dp(ctx, 12), dp(ctx, 18), dp(ctx, 12));
        button.setMinHeight(dp(ctx, 48));
        return button;
    }

    static Button primaryButton(Context ctx, String label) {
        return button(ctx, label, PRIMARY, Color.WHITE);
    }

    static Button secondaryButton(Context ctx, String label) {
        Button button = button(ctx, label, CHIP_BG, PRIMARY_DARK);
        return button;
    }

    static Button ghostButton(Context ctx, String label) {
        Button button = button(ctx, label, Color.TRANSPARENT, MUTED);
        button.setMinHeight(dp(ctx, 44));
        return button;
    }

    static EditText input(Context ctx, String hint, String value) {
        EditText edit = new EditText(ctx);
        edit.setHint(hint);
        edit.setText(value == null ? "" : value);
        edit.setTextColor(INK);
        edit.setHintTextColor(0xFFA49CC0);
        edit.setTextSize(16);
        edit.setSingleLine(true);
        edit.setInputType(InputType.TYPE_CLASS_TEXT);
        edit.setBackground(roundedStroke(CARD, LINE, 12, ctx));
        edit.setPadding(dp(ctx, 14), dp(ctx, 12), dp(ctx, 14), dp(ctx, 12));
        return edit;
    }

    static TextView label(Context ctx, String value) {
        TextView view = text(ctx, value, 13, MUTED, true);
        view.setAllCaps(true);
        view.setLetterSpacing(0.04f);
        return view;
    }

    static View spacer(Context ctx, int heightDp) {
        View view = new View(ctx);
        view.setLayoutParams(new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, dp(ctx, heightDp)));
        return view;
    }

    static LinearLayout.LayoutParams matchWrap() {
        return new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT);
    }

    static LinearLayout.LayoutParams wrapWrap() {
        return new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.WRAP_CONTENT, ViewGroup.LayoutParams.WRAP_CONTENT);
    }

    static LinearLayout.LayoutParams weight(float weight) {
        return new LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, weight);
    }

    static LinearLayout.LayoutParams withTop(View view, Context ctx, int topDp) {
        LinearLayout.LayoutParams params = matchWrap();
        params.topMargin = dp(ctx, topDp);
        return params;
    }

    /** Linha com título, descrição e interruptor. */
    static LinearLayout toggleRow(Context ctx, String title, String description,
                                  boolean checked, java.util.function.Consumer<Boolean> onChange) {
        LinearLayout row = row(ctx);
        row.setPadding(0, dp(ctx, 10), 0, dp(ctx, 10));
        LinearLayout texts = column(ctx);
        texts.addView(text(ctx, title, 16, INK, true));
        if (description != null) texts.addView(text(ctx, description, 13, MUTED, false));
        row.addView(texts, weight(1));
        Switch toggle = new Switch(ctx);
        toggle.setChecked(checked);
        toggle.setThumbTintList(new ColorStateList(
                new int[][]{{android.R.attr.state_checked}, {}},
                new int[]{Color.WHITE, Color.WHITE}));
        toggle.setTrackTintList(new ColorStateList(
                new int[][]{{android.R.attr.state_checked}, {}},
                new int[]{PRIMARY, 0xFFCFC8E8}));
        toggle.setOnCheckedChangeListener((button, isChecked) -> onChange.accept(isChecked));
        row.addView(toggle);
        row.setOnClickListener(v -> toggle.toggle());
        return row;
    }

    /** Controle segmentado: devolve a view; o clique chama onPick e redesenha. */
    static LinearLayout segmented(Context ctx, String[] options, int selected,
                                  java.util.function.IntConsumer onPick) {
        LinearLayout row = row(ctx);
        row.setBackground(rounded(CHIP_BG, 14, ctx));
        row.setPadding(dp(ctx, 4), dp(ctx, 4), dp(ctx, 4), dp(ctx, 4));
        for (int i = 0; i < options.length; i++) {
            final int index = i;
            Button button = new Button(ctx);
            button.setText(options[i]);
            button.setAllCaps(false);
            button.setTextSize(14);
            button.setTypeface(Typeface.DEFAULT_BOLD);
            button.setStateListAnimator(null);
            button.setMinHeight(dp(ctx, 42));
            button.setPadding(dp(ctx, 6), dp(ctx, 8), dp(ctx, 6), dp(ctx, 8));
            if (i == selected) {
                button.setBackground(rounded(CARD, 11, ctx));
                button.setTextColor(PRIMARY_DARK);
                button.setElevation(dp(ctx, 1));
            } else {
                button.setBackgroundColor(Color.TRANSPARENT);
                button.setTextColor(MUTED);
            }
            button.setOnClickListener(v -> onPick.accept(index));
            row.addView(button, weight(1));
        }
        return row;
    }


    /** Linha com caixa de seleção, título e descrição (etapa Permissões). */
    static LinearLayout checkRow(Context ctx, String title, String description,
                                 boolean checked,
                                 java.util.function.Consumer<Boolean> onChange) {
        LinearLayout row = row(ctx);
        row.setPadding(0, dp(ctx, 9), 0, dp(ctx, 9));
        CheckBox box = new CheckBox(ctx);
        box.setChecked(checked);
        box.setButtonTintList(new ColorStateList(
                new int[][]{{android.R.attr.state_checked}, {}},
                new int[]{PRIMARY, MUTED}));
        box.setOnCheckedChangeListener((button, isChecked) -> onChange.accept(isChecked));
        row.addView(box);
        LinearLayout texts = column(ctx);
        texts.addView(text(ctx, title, 16, INK, false));
        if (description != null) texts.addView(text(ctx, description, 13, MUTED, false));
        LinearLayout.LayoutParams params = weight(1);
        params.leftMargin = dp(ctx, 6);
        row.addView(texts, params);
        row.setOnClickListener(v -> box.toggle());
        return row;
    }

    /** Linha título + menu suspenso (como nos prints: valor laranja com seta). */
    static LinearLayout dropdownRow(Context ctx, String title, String[] options,
                                    int selected, java.util.function.IntConsumer onPick) {
        LinearLayout row = row(ctx);
        row.setPadding(0, dp(ctx, 8), 0, dp(ctx, 8));
        row.addView(text(ctx, title, 16, INK, false), weight(1));
        Spinner spinner = new Spinner(ctx);
        ArrayAdapter<String> adapter = new ArrayAdapter<>(ctx,
                android.R.layout.simple_spinner_dropdown_item, options);
        spinner.setAdapter(adapter);
        spinner.setSelection(Math.max(0, Math.min(options.length - 1, selected)));
        spinner.setOnItemSelectedListener(new android.widget.AdapterView.OnItemSelectedListener() {
            private boolean first = true;
            @Override
            public void onItemSelected(android.widget.AdapterView<?> parent, View view,
                                       int position, long id) {
                if (first) { first = false; return; }
                onPick.accept(position);
            }
            @Override
            public void onNothingSelected(android.widget.AdapterView<?> parent) {}
        });
        row.addView(spinner);
        return row;
    }

    /** Linha título + valor + controle deslizante. */
    static LinearLayout sliderRow(Context ctx, String title, int value, int min, int max,
                                  String suffix, java.util.function.IntConsumer onChange) {
        LinearLayout column = column(ctx);
        column.setPadding(0, dp(ctx, 8), 0, dp(ctx, 4));
        LinearLayout header = row(ctx);
        header.addView(text(ctx, title, 16, INK, false), weight(1));
        TextView valueView = text(ctx, value + suffix, 15, PRIMARY_DARK, true);
        header.addView(valueView);
        column.addView(header);
        SeekBar seek = new SeekBar(ctx);
        seek.setMax(max - min);
        seek.setProgress(Math.max(0, Math.min(max - min, value - min)));
        seek.setProgressTintList(ColorStateList.valueOf(PRIMARY));
        seek.setThumbTintList(ColorStateList.valueOf(PRIMARY_DARK));
        seek.setOnSeekBarChangeListener(new SeekBar.OnSeekBarChangeListener() {
            @Override
            public void onProgressChanged(SeekBar bar, int progress, boolean fromUser) {
                valueView.setText((progress + min) + suffix);
                if (fromUser) onChange.accept(progress + min);
            }
            @Override public void onStartTrackingTouch(SeekBar bar) {}
            @Override public void onStopTrackingTouch(SeekBar bar) {}
        });
        column.addView(seek);
        return column;
    }

    static String hex(int color) {
        return String.format("#%06X", color & 0xFFFFFF);
    }

    static int parseColor(String hex, int fallback) {
        try {
            return Color.parseColor(hex);
        } catch (Exception e) {
            return fallback;
        }
    }
}

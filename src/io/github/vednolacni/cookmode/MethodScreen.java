// SPDX-License-Identifier: Apache-2.0
package io.github.vednolacni.cookmode;

import android.animation.ValueAnimator;
import android.graphics.Color;
import android.graphics.Paint;
import android.os.Bundle;
import android.view.Gravity;
import android.view.View;
import android.view.accessibility.AccessibilityNodeInfo;
import android.widget.CheckBox;
import android.widget.FrameLayout;
import android.widget.ImageView;
import android.widget.LinearLayout;
import android.widget.ScrollView;
import android.widget.TextView;
import java.util.ArrayList;
import java.util.Collections;
import java.util.List;

/**
 * Cooking with every step on one page beside the ingredients, the way a recipe reads on paper. A touch on a step folds it
 * to its number, as done, and another opens it again. The first step not folded is the one at hand: it alone has the teal
 * number and a ground of its own, and Next is done with it. {@link StepScreen} is the other way to cook.
 */
final class MethodScreen implements Screen {
    /** Beside the steps the ingredients take this share of the width, and no less or more than this. */
    private static final int PANEL_SHARE_PERCENT = 38;
    private static final int PANEL_LEAST_DP = 280;
    private static final int PANEL_MOST_DP = 400;
    /** Without ingredients beside them the steps stay in the middle of a wide screen, in lines an eye can follow. */
    private static final int STEPS_MOST_DP = 840;
    /** The words take this share of the size they have at least with the screen to themselves, so several steps are in view. */
    private static final float WORDS_SHARE = 0.75f;
    private static final int WORDS_LEAST_SP = 14;
    private static final int ROW_PADDING_DP = 8;
    /** The room under a step's words is theirs, so a touch just under a timer in their last line still lands on it. */
    private static final int WORDS_REACH_DP = 8;
    /** How much stays in view of what is before a step that was brought into view: a folded step and the gap after it. */
    private static final int BEFORE_DP = 56;
    private static final int GAP_DP = 4;
    /** A step's photos are no higher than this, nor than this share of the screen. */
    private static final int PHOTOS_MOST_DP = 220;
    private static final int PHOTOS_SHARE_PERCENT = 35;
    /** The middle of a capital or a digit is this share of the text's size above its baseline. */
    private static final float LETTER_MIDDLE = 0.36f;

    private final Parts parts;
    private final Ui.Actions actions;
    private final Images images;
    private final Runnable openTimers;
    /** Called when the steps moved under a finger that may land again. */
    private final Runnable moved;
    private final boolean wide;
    private final int width;
    private final int height;
    private final CookingFrame frame;
    private final View panel;
    private final IngredientList ingredients;
    private final Steps scroll;
    private final LinearLayout list;
    private final TextView fixedNote;
    private final List<Row> rows = new ArrayList<>();
    private List<Model.Step> shownSteps;
    private int shownSize;
    /** The row of the step at hand, or null when every step is folded. */
    private Row atHand;
    private boolean panelOpen;

    /** panelOpen is whether a narrow screen shows the ingredients in place of the steps. A wide one always has both. */
    MethodScreen(Parts parts, Ui.Actions actions, Images images, Strings strings, boolean withPlan, boolean wide, int widthPx, int heightPx, boolean panelOpen, Runnable openTimers, Runnable moved) {
        this.parts = parts;
        this.actions = actions;
        this.images = images;
        this.wide = wide;
        this.width = widthPx;
        this.height = heightPx;
        this.panelOpen = panelOpen;
        this.openTimers = openTimers;
        this.moved = moved;
        frame = new CookingFrame(parts, actions, images, strings, withPlan, wide, widthPx, heightPx, false, actions::backToRecipe, openTimers, wide ? null : this::togglePanel);

        // The ingredients as on the recipe's own page, where the cook has just seen them.
        ingredients = new IngredientList(parts, actions, "surface");
        LinearLayout inner = parts.column();
        inner.setPadding(parts.px(16), parts.px(6), parts.px(12), parts.px(16));
        inner.addView(parts.text(strings.ingredients, 18, 700, "onSurface", 1), parts.wide());
        inner.addView(ingredients.view(), parts.wide(6));
        ScrollView panelScroll = new ScrollView(parts.context());
        panelScroll.addView(inner, new ScrollView.LayoutParams(Parts.MATCH, Parts.WRAP));
        panel = panelScroll;
        int beside = Math.max(parts.px(PANEL_LEAST_DP), Math.min(parts.px(PANEL_MOST_DP), widthPx * PANEL_SHARE_PERCENT / 100));
        frame.middle.addView(panel, new LinearLayout.LayoutParams(wide ? beside : Parts.MATCH, Parts.MATCH));

        list = parts.column();
        fixedNote = parts.fixedNote();
        scroll = new Steps();
        scroll.addView(list, new ScrollView.LayoutParams(Parts.MATCH, Parts.WRAP));
        frame.middle.addView(scroll, new LinearLayout.LayoutParams(0, Parts.MATCH, 1));
        frame.panel(panelOpen);
    }

    @Override public View view() {
        return frame.view();
    }

    boolean panelOpen() {
        return panelOpen;
    }

    @Override public void show(Model model) {
        Recipe recipe = model.recipe;
        frame.show(model, recipe != null && recipe.servings > 0 ? model.strings.servings(model.servings, recipe.servingsText) : "");
        if (recipe != null) ingredients.show(model);
        showPanel(!model.ingredients.isEmpty());

        // New words mean new rows. Anything else changes the rows that are there, so a finger on one finds it where it was.
        int size = Math.round(model.textSize * WORDS_SHARE);
        boolean built = model.steps != shownSteps || size != shownSize;
        if (built) {
            shownSteps = model.steps;
            shownSize = size;
            build(model, size);
        }
        Row opened = null;
        Row next = null;
        boolean folds = false;
        for (Row row : rows) {
            boolean folded = model.folded.contains(row.index);
            boolean hand = !folded && row.index == model.pageNumber - 1;
            if (hand) next = row;
            if (!built && folded != row.folded) {
                folds = true;
                if (!folded) opened = row;
            }
            if (built || folded != row.folded || hand != (row == atHand)) row.show(folded, hand);
        }
        boolean onward = next != null && next != atHand;
        atHand = next;
        if (built) scroll.reveal(next, false, false);
        else if (opened != null) scroll.reveal(opened, true, true);
        else if (onward) scroll.reveal(next, false, true);
        // Rows made again can have another step where the finger is.
        if (folds || built) moved.run();
    }

    private void build(Model model, int size) {
        rows.clear();
        list.removeAllViews();
        fixedNote.setText(model.fixedNote);
        fixedNote.setVisibility(model.fixedNote.isEmpty() ? View.GONE : View.VISIBLE);
        LinearLayout.LayoutParams noteAt = parts.wide(6);
        noteAt.setMarginStart(parts.px(12));
        noteAt.bottomMargin = parts.px(6);
        list.addView(fixedNote, noteAt);
        // The photos of a page just opened go before anything still on its way, from the top step down.
        images.newest();
        for (Model.Step step : model.steps) {
            Row row = new Row(step, model, size);
            rows.add(row);
            list.addView(row.line, parts.wide(GAP_DP));
        }
    }

    private void togglePanel() {
        panelOpen = !panelOpen;
        frame.panel(panelOpen);
        showPanel(true);
    }

    /** Beside the steps or in place of them. listed is whether the recipe has any ingredients, without which a wide screen is the steps' alone. */
    private void showPanel(boolean listed) {
        boolean shows = wide ? listed : panelOpen;
        panel.setVisibility(shows ? View.VISIBLE : View.GONE);
        scroll.setVisibility(!wide && shows ? View.GONE : View.VISIBLE);
        int side = shows ? parts.px(12) : Math.max(parts.px(12), (width - parts.px(STEPS_MOST_DP)) / 2);
        list.setPadding(shows ? parts.px(GAP_DP) : side, 0, side, parts.px(16));
    }

    /** A timer the step names starts once. Pressing it again shows how it is doing. */
    private void startOrShow(Model.Step step, StepText.Run timer) {
        if (!actions.stepTimer(step, timer.text, timer.seconds)) openTimers.run();
    }

    /** One step: its number, and beside it its words or, once it is folded, only what it is called. The whole row is its button. */
    private final class Row {
        final int index;
        final LinearLayout line;
        boolean folded;
        private final TextView number;
        private final View done;
        private final TextView name;
        private final LinearLayout body;
        /** The step's photos, or null when it has none. */
        private final StepPhotos photos;

        Row(Model.Step step, Model model, int size) {
            Strings strings = model.strings;
            index = step.number - 1;
            line = parts.row();
            line.setGravity(Gravity.TOP);
            line.setBaselineAligned(false);
            line.setPadding(parts.px(12), parts.px(ROW_PADDING_DP), parts.px(16), parts.px(ROW_PADDING_DP));

            FrameLayout circle = new FrameLayout(parts.context());
            number = parts.stepNumber();
            number.setText(String.valueOf(step.number));
            circle.addView(number, new FrameLayout.LayoutParams(Parts.WRAP, parts.px(Parts.NUMBER_DP)));
            ImageView check = new ImageView(parts.context());
            check.setScaleType(ImageView.ScaleType.CENTER);
            check.setImageDrawable(parts.icon("mdi:check", "onSurfaceVariant"));
            check.setBackground(parts.round(parts.theme().color("surfaceContainerHighest"), 100));
            done = check;
            circle.addView(done, new FrameLayout.LayoutParams(parts.px(Parts.NUMBER_DP), parts.px(Parts.NUMBER_DP)));
            line.addView(circle, parts.wrap());

            String called = strings.stepWord + " " + step.number + (step.title.isEmpty() ? "" : " · " + step.title);
            name = parts.text(called, 16, 500, "onSurfaceVariant", 1);
            name.setGravity(Gravity.CENTER_VERTICAL);
            name.setMinHeight(parts.px(Parts.NUMBER_DP));
            line.addView(name, beside());

            body = parts.column();
            if (!step.title.isEmpty()) {
                TextView title = parts.text(step.title, 18, 700, "onSurface", 2);
                title.setPadding(0, level(title), 0, 0);
                body.addView(title, parts.wide());
            }
            StepWords words = new StepWords(parts, size, 500, timer -> startOrShow(step, timer));
            words.keepSize(size, WORDS_LEAST_SP);
            words.show(step.runs, strings.startTimer);
            words.setPadding(0, step.title.isEmpty() ? level(words) : parts.px(2), 0, parts.px(WORDS_REACH_DP));
            if (words.length() > 0) body.addView(words, parts.wide());
            if (step.ownTimer != null) {
                FlowLayout chips = new FlowLayout(parts.context(), parts.px(8), parts.px(StepScreen.CHIP_REACH_DP));
                chips.addView(parts.timerChip(step.ownTimer, () -> startOrShow(step, step.ownTimer)));
                body.addView(chips, parts.wide());
            }
            // Where the ingredients are a button away, a step says which of them it takes.
            List<String> takes = wide ? Collections.<String>emptyList() : takes(step, model);
            if (!takes.isEmpty()) body.addView(parts.text(String.join(" · ", takes), 15, 400, "onSurfaceVariant", 0), after());
            if (!step.fixedNote.isEmpty()) {
                TextView note = parts.fixedNote();
                note.setText(step.fixedNote);
                note.setVisibility(View.VISIBLE);
                body.addView(note, after());
            }
            photos = step.pictures.isEmpty() ? null : new StepPhotos(parts, images, actions::imageHeaders, null);
            if (photos != null) {
                photos.show(step.pictures);
                LinearLayout.LayoutParams photosAt = new LinearLayout.LayoutParams(Parts.MATCH, Math.min(parts.px(PHOTOS_MOST_DP), height * PHOTOS_SHARE_PERCENT / 100));
                photosAt.bottomMargin = parts.px(WORDS_REACH_DP);
                body.addView(photos, photosAt);
            }
            line.addView(body, beside());

            StringBuilder spoken = new StringBuilder(strings.stepWord).append(' ').append(step.number);
            if (!step.title.isEmpty()) spoken.append(", ").append(step.title);
            String shortly = spoken.toString();
            spoken.append(". ").append(words.getText());
            if (!takes.isEmpty()) spoken.append('\n').append(String.join(", ", takes));
            if (!step.fixedNote.isEmpty()) spoken.append('\n').append(step.fixedNote);
            String whole = spoken.toString();
            // TalkBack reads the row as one thing to tick off, and has the timers in its words as actions on it.
            line.setAccessibilityDelegate(new View.AccessibilityDelegate() {
                @Override public void onInitializeAccessibilityNodeInfo(View host, AccessibilityNodeInfo info) {
                    super.onInitializeAccessibilityNodeInfo(host, info);
                    info.setClassName(CheckBox.class.getName());
                    info.setCheckable(true);
                    info.setChecked(folded);
                    info.setContentDescription(folded ? shortly : whole);
                    if (!folded) words.offerTimers(info);
                }

                @Override public boolean performAccessibilityAction(View host, int action, Bundle arguments) {
                    return !folded && words.startOffered(action) || super.performAccessibilityAction(host, action, arguments);
                }
            });
            Parts.onTap(line, () -> actions.fold(step));
        }

        void show(boolean fold, boolean hand) {
            folded = fold;
            number.setVisibility(fold ? View.GONE : View.VISIBLE);
            parts.stepNumber(number, hand);
            done.setVisibility(fold ? View.VISIBLE : View.GONE);
            name.setVisibility(fold ? View.VISIBLE : View.GONE);
            body.setVisibility(fold ? View.GONE : View.VISIBLE);
            line.setBackground(parts.ripple(hand ? parts.theme().color("surfaceContainerHigh") : Color.TRANSPARENT, parts.theme().radiusRow()));
        }

        private LinearLayout.LayoutParams beside() {
            LinearLayout.LayoutParams at = parts.fill(1);
            at.setMarginStart(parts.px(14));
            return at;
        }

        /** A line under the words, as far from what comes after it as the words are. */
        private LinearLayout.LayoutParams after() {
            LinearLayout.LayoutParams at = parts.wide();
            at.bottomMargin = parts.px(WORDS_REACH_DP);
            return at;
        }

        /** How far down a first line starts so that its letters stand level with the number in its circle. */
        private int level(TextView text) {
            Paint.FontMetrics metrics = text.getPaint().getFontMetrics();
            return Math.max(0, Math.round(parts.px(Parts.NUMBER_DP) / 2f + metrics.top + text.getTextSize() * LETTER_MIDDLE));
        }

        private List<String> takes(Model.Step step, Model model) {
            List<String> lines = new ArrayList<>();
            for (Recipe.Ingredient ingredient : step.ingredients) if (!ingredient.header) lines.add(ingredient.line(model.factor, model.strings.language));
            return lines;
        }
    }

    /** The steps, which bring one of them into view once they are laid out and its place is known. */
    private final class Steps extends ScrollView {
        private Row wanted;
        private boolean least;
        private boolean smooth;

        Steps() {
            super(parts.context());
        }

        /**
         * Bring this step into view unless all of it is. least moves no further than that takes, for a step under the finger
         * that opened it. Otherwise it goes near the top, where what comes after it is in view as well.
         */
        void reveal(Row row, boolean least, boolean smooth) {
            wanted = row;
            this.least = least;
            this.smooth = smooth;
            requestLayout();
        }

        @Override protected void onSizeChanged(int newWidth, int newHeight, int oldWidth, int oldHeight) {
            super.onSizeChanged(newWidth, newHeight, oldWidth, oldHeight);
            // The first timer takes a row above the page. The step at hand, if it was in view, stays there.
            if (wanted != null || atHand == null || oldHeight <= 0 || !inView(atHand.line, oldHeight)) return;
            wanted = atHand;
            least = true;
            smooth = false;
        }

        @Override protected void onLayout(boolean changed, int left, int top, int right, int bottom) {
            super.onLayout(changed, left, top, right, bottom);
            if (bottom <= top) return;
            if (wanted != null) bring(wanted.line, bottom - top);
            wanted = null;
            nearPhotos();
        }

        @Override protected void onScrollChanged(int left, int top, int oldLeft, int oldTop) {
            super.onScrollChanged(left, top, oldLeft, oldTop);
            nearPhotos();
        }

        /** The photos of open steps a screenful away or closer are in memory, so they are there by the time the steps are scrolled to them. */
        private void nearPhotos() {
            int from = getScrollY() - getHeight();
            int to = getScrollY() + 2 * getHeight();
            for (Row row : rows) if (row.photos != null) row.photos.near(!row.folded && row.line.getBottom() >= from && row.line.getTop() <= to);
        }

        private void bring(View row, int room) {
            if (inView(row, room)) return;
            int gap = parts.px(GAP_DP);
            int before = parts.px(BEFORE_DP);
            int to = row.getTop() - (row.getHeight() > room - before ? gap : before);
            // No further than its end, where it opened below the edge.
            if (least && row.getTop() > getScrollY()) to = Math.min(row.getTop() - gap, row.getBottom() + gap - room);
            // Whoever turned the tablet's animations off, as some do against dizziness, gets the new place at once.
            if (smooth && ValueAnimator.areAnimatorsEnabled()) smoothScrollTo(0, to);
            else scrollTo(0, to);
        }

        private boolean inView(View row, int room) {
            return row.getTop() >= getScrollY() && row.getBottom() <= getScrollY() + room;
        }
    }
}

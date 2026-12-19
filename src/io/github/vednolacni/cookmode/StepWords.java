// SPDX-License-Identifier: Apache-2.0
package io.github.vednolacni.cookmode;

import android.text.SpannableStringBuilder;
import android.text.Spanned;
import android.text.TextPaint;
import android.util.TypedValue;
import android.view.MotionEvent;
import android.view.accessibility.AccessibilityNodeInfo;
import android.widget.TextView;
import java.util.ArrayList;
import java.util.List;
import java.util.function.Consumer;

/**
 * A step's words with each duration drawn as a timer chip that starts when tapped, the same where a step has the screen
 * to itself and where they are all on one page.
 */
final class StepWords extends TextView {
    static final float LINE_SPACING = 1.28f;
    /** How far outside a timer chip a touch still counts as on it. */
    private static final int CHIP_MARGIN_DP = 8;
    /**
     * TalkBack's actions that start the timers, one id for each timer in the words. Android's own actions are single bits
     * up to 0x200000 or ids in its own resources, so these cannot be taken for one.
     */
    private static final int TIMER_ACTIONS = 0x7C000000;

    private final Parts parts;
    private final Consumer<StepText.Run> start;
    /** The timers in the words, in order, for TalkBack, which cannot touch a chip drawn in them. */
    private final List<StepText.Run> timers = new ArrayList<>();
    private String startWords = "%s";
    private ChipSpan pressed;
    /** The size these words keep by themselves, as far as their chips fit the line, or 0 where the page sets it. */
    private int chosenSp;
    private int leastSp;

    /** start is what a tap on a timer does. */
    StepWords(Parts parts, float sp, int weight, Consumer<StepText.Run> start) {
        super(parts.context());
        this.parts = parts;
        this.start = start;
        parts.theme().styleText(this, sp, weight, "onSurface");
        setLineSpacing(0, LINE_SPACING);
        setOnTouchListener((view, event) -> touched(event));
    }

    /** From now on the words are this large, or smaller down to least where a chip, which cannot wrap, is wider than the line. */
    void keepSize(int sp, int least) {
        chosenSp = sp;
        leastSp = least;
        setTextSize(TypedValue.COMPLEX_UNIT_SP, sp);
    }

    /** Show these words. startTimer takes a timer's duration and is how TalkBack offers it. */
    void show(List<StepText.Run> runs, String startTimer) {
        startWords = startTimer;
        timers.clear();
        SpannableStringBuilder words = new SpannableStringBuilder();
        int background = parts.theme().color("primaryContainer");
        int foreground = parts.theme().color("onSurface");
        for (StepText.Run run : runs) {
            int from = words.length();
            words.append(run.text);
            if (!run.timer()) continue;
            timers.add(run);
            Runnable tap = () -> start.accept(run);
            words.setSpan(new ChipSpan(background, foreground, parts.theme().iconPath("mdi:timer-outline"), parts.px(8), tap), from, words.length(), Spanned.SPAN_EXCLUSIVE_EXCLUSIVE);
        }
        setText(words);
    }

    /** Offers each timer in the words as an action of the view TalkBack reads them from. */
    void offerTimers(AccessibilityNodeInfo info) {
        for (int i = 0; i < timers.size(); i++) {
            info.addAction(new AccessibilityNodeInfo.AccessibilityAction(TIMER_ACTIONS + i, String.format(startWords, timers.get(i).text)));
        }
    }

    /** Starts the timer if the action is one of those offered. */
    boolean startOffered(int action) {
        int index = action - TIMER_ACTIONS;
        if (index < 0 || index >= timers.size()) return false;
        StepText.Run timer = timers.get(index);
        Parts.guard(() -> start.accept(timer));
        return true;
    }

    /** A tap on a timer chip starts it. Every other touch goes on to what is around the words. */
    private boolean touched(MotionEvent event) {
        float margin = parts.px(CHIP_MARGIN_DP);
        switch (event.getActionMasked()) {
            case MotionEvent.ACTION_DOWN:
                pressed = ChipSpan.at(this, event.getX(), event.getY(), margin);
                return pressed != null;
            case MotionEvent.ACTION_UP:
                ChipSpan chip = pressed;
                pressed = null;
                if (chip != null && chip == ChipSpan.at(this, event.getX(), event.getY(), margin)) Parts.guard(chip.tap);
                return chip != null;
            case MotionEvent.ACTION_CANCEL:
                pressed = null;
                return false;
            default:
                return pressed != null;
        }
    }

    @Override protected void onMeasure(int widthSpec, int heightSpec) {
        if (chosenSp > 0 && MeasureSpec.getMode(widthSpec) != MeasureSpec.UNSPECIFIED) fitChips(MeasureSpec.getSize(widthSpec) - getPaddingLeft() - getPaddingRight());
        super.onMeasure(widthSpec, heightSpec);
    }

    private void fitChips(int width) {
        CharSequence words = getText();
        if (width <= 0 || timers.isEmpty() || !(words instanceof Spanned)) return;
        TextPaint paint = new TextPaint(getPaint());
        int sp = chosenSp;
        while (true) {
            paint.setTextSize(TypedValue.applyDimension(TypedValue.COMPLEX_UNIT_SP, sp, getResources().getDisplayMetrics()));
            if (sp <= leastSp || ChipSpan.widest((Spanned) words, paint) <= width) break;
            sp--;
        }
        if (paint.getTextSize() != getTextSize()) setTextSize(TypedValue.COMPLEX_UNIT_SP, sp);
    }
}

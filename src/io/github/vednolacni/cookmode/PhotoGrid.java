// SPDX-License-Identifier: Apache-2.0
package io.github.vednolacni.cookmode;

/**
 * Where a step's photos go in the room they have. Every photo is shown whole, so what counts is how large one of the
 * usual shape, four by three, comes out: beside the words or under them, and in how many columns when there are several.
 */
final class PhotoGrid {
    private PhotoGrid() {}

    /** How wide a photo of the usual shape is at its largest in a room. */
    static int fitted(int width, int height) {
        return Math.max(0, Math.min(width, height * 4 / 3));
    }

    /** The width the photos take of a room they share with the words beside them: five parts in eleven. */
    static int besideWidth(int width, int gap) {
        return Math.max(0, (width - gap) * 5 / 11);
    }

    /** The height the photos take of a room they share with the words above them: half. */
    static int underHeight(int height, int gap) {
        return Math.max(0, (height - gap) / 2);
    }

    /**
     * Whether the photos go beside the words rather than under them: where that shows a photo at least as large. So they
     * stand beside the words on a tablet lying down, also with the ingredients open, and under them on one standing up.
     */
    static boolean beside(int width, int height, int besideGap, int underGap) {
        return fitted(besideWidth(width, besideGap), height) >= fitted(width, underHeight(height, underGap));
    }

    /** How many columns show this many photos largest in a room. */
    static int columns(int count, int width, int height, int gap) {
        int best = 1;
        int largest = -1;
        for (int columns = 1; columns <= count; columns++) {
            int rows = (count + columns - 1) / columns;
            int fitted = fitted((width - (columns - 1) * gap) / columns, (height - (rows - 1) * gap) / rows);
            if (fitted > largest) {
                best = columns;
                largest = fitted;
            }
        }
        return best;
    }

    /**
     * The room of one photo among count in a grid of this many columns, as left, top, right and bottom. A last row with
     * fewer photos stands in the middle.
     */
    static int[] cell(int index, int count, int columns, int width, int height, int gap) {
        int rows = (count + columns - 1) / columns;
        int cellWidth = Math.max(0, (width - (columns - 1) * gap) / columns);
        int cellHeight = Math.max(0, (height - (rows - 1) * gap) / rows);
        int row = index / columns;
        int inRow = row == rows - 1 ? count - row * columns : columns;
        int indent = Math.max(0, (width - inRow * cellWidth - (inRow - 1) * gap) / 2);
        int left = indent + (index % columns) * (cellWidth + gap);
        int top = row * (cellHeight + gap);
        return new int[] {left, top, left + cellWidth, top + cellHeight};
    }

    /**
     * Where photos go in a list, in which everything starts at one edge: in rows from that edge and from the top, the
     * photos of a row equally high and each as wide as its shape makes it. A row too wide for the room is lower. sizes
     * are the pictures' own widths and heights, or zeros for one that is not here yet, which has the usual shape until then.
     */
    static int[][] inRows(int[][] sizes, int columns, int width, int height, int gap) {
        int count = sizes.length;
        int rows = Math.max(1, (count + columns - 1) / columns);
        int most = Math.max(0, (height - (rows - 1) * gap) / rows);
        int[][] places = new int[count][];
        int top = 0;
        for (int from = 0; from < count; from += columns) {
            int to = Math.min(count, from + columns);
            double shapes = 0;
            for (int i = from; i < to; i++) shapes += shape(sizes[i]);
            double high = Math.min(most, Math.max(0, width - (to - from - 1) * gap) / shapes);
            int bottom = top + Math.max(1, (int) Math.round(high));
            double before = 0;
            for (int i = from; i < to; i++) {
                int left = (int) Math.round(high * before) + (i - from) * gap;
                before += shape(sizes[i]);
                int right = (int) Math.round(high * before) + (i - from) * gap;
                places[i] = new int[] {left, top, Math.max(left + 1, right), bottom};
            }
            top = bottom + gap;
        }
        return places;
    }

    /** How many times as wide as it is high a picture of this size is. */
    private static double shape(int[] size) {
        return size[0] > 0 && size[1] > 0 ? (double) size[0] / size[1] : 4 / 3.0;
    }

    /** A picture as large as its room lets it be with none of it lost, in the middle of the room. */
    static int[] fit(int[] room, int pictureWidth, int pictureHeight) {
        int width = room[2] - room[0];
        int height = room[3] - room[1];
        if (pictureWidth <= 0 || pictureHeight <= 0 || width <= 0 || height <= 0) return room;
        int fittedWidth = width;
        int fittedHeight = (int) Math.round((double) width * pictureHeight / pictureWidth);
        if (fittedHeight > height) {
            fittedHeight = height;
            fittedWidth = (int) Math.round((double) height * pictureWidth / pictureHeight);
        }
        fittedWidth = Math.max(1, Math.min(width, fittedWidth));
        fittedHeight = Math.max(1, Math.min(height, fittedHeight));
        int left = room[0] + (width - fittedWidth) / 2;
        int top = room[1] + (height - fittedHeight) / 2;
        return new int[] {left, top, left + fittedWidth, top + fittedHeight};
    }

    /** A place in a room this wide as it is where reading goes from right to left: as far from the right edge as it was from the left. */
    static int[] mirrored(int[] place, int width) {
        return new int[] {width - place[2], place[1], width - place[0], place[3]};
    }
}

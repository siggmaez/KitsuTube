/*
 * KitsuTube (GPL-3.0). The game of chess Mittens asks for at the end: the full rules of moving,
 * and a weak opponent (about 300 on the usual scale). The player is white.
 */
package cat.kitsune.tube;

import java.util.ArrayList;
import java.util.List;
import java.util.Random;

final class GameChess {

    static final int PAWN = 1, KNIGHT = 2, BISHOP = 3, ROOK = 4, QUEEN = 5, KING = 6;
    static final int ON = 0, WHITE_WON = 1, BLACK_WON = 2, DRAW = 3;
    private static final int[] WORTH = {0, 1, 3, 3, 5, 9, 0};
    private static final int[][] LEAPS = {{1, 2}, {2, 1}, {2, -1}, {1, -2}, {-1, -2}, {-2, -1}, {-2, 1}, {-1, 2}};
    private static final int[][] LINES = {{1, 0}, {-1, 0}, {0, 1}, {0, -1}, {1, 1}, {1, -1}, {-1, 1}, {-1, -1}};

    /** Row 0 is black's back rank. White pieces are positive, black negative. */
    final int[] board = new int[64];
    boolean white = true;
    private int castles = 15; // 1 2: white short and long, 4 8: black
    private int passed = -1; // the square a pawn has just stepped over
    private int quiet; // half moves since a capture or a pawn's step

    GameChess() {
        int[] back = {ROOK, KNIGHT, BISHOP, QUEEN, KING, BISHOP, KNIGHT, ROOK};
        for (int i = 0; i < 8; i++) {
            board[i] = -back[i];
            board[8 + i] = -PAWN;
            board[48 + i] = PAWN;
            board[56 + i] = back[i];
        }
    }

    private GameChess(GameChess of) {
        System.arraycopy(of.board, 0, board, 0, 64);
        white = of.white;
        castles = of.castles;
        passed = of.passed;
        quiet = of.quiet;
    }

    /** A move is from * 64 + to; a pawn reaching the end becomes a queen. */
    List<Integer> moves() {
        List<Integer> legal = new ArrayList<>();
        for (int move : loose()) {
            GameChess after = new GameChess(this);
            after.play(move);
            if (!after.attacked(after.king(white), !white)) legal.add(move);
        }
        return legal;
    }

    private List<Integer> loose() {
        List<Integer> all = new ArrayList<>();
        int side = white ? 1 : -1;
        for (int from = 0; from < 64; from++) {
            int piece = board[from] * side;
            if (piece <= 0) continue;
            int row = from / 8, column = from % 8;
            if (piece == PAWN) {
                int ahead = row - side;
                if (ahead < 0 || ahead > 7) continue;
                if (board[ahead * 8 + column] == 0) {
                    all.add(from * 64 + ahead * 8 + column);
                    int two = row - 2 * side;
                    if (row == (white ? 6 : 1) && board[two * 8 + column] == 0) all.add(from * 64 + two * 8 + column);
                }
                for (int beside = -1; beside <= 1; beside += 2) {
                    int to = column + beside;
                    if (to < 0 || to > 7) continue;
                    int square = ahead * 8 + to;
                    if (board[square] * side < 0 || square == passed) all.add(from * 64 + square);
                }
            } else if (piece == KNIGHT || piece == KING) {
                for (int[] by : piece == KNIGHT ? LEAPS : LINES) add(all, from, row + by[1], column + by[0], side);
                if (piece == KING) castle(all, from);
            } else {
                for (int i = piece == BISHOP ? 4 : 0; i < (piece == ROOK ? 4 : 8); i++) {
                    for (int far = 1; far < 8; far++) {
                        if (!add(all, from, row + LINES[i][1] * far, column + LINES[i][0] * far, side)) break;
                    }
                }
            }
        }
        return all;
    }

    /** Adds the step if it may be made; true when a sliding piece may go on beyond it. */
    private boolean add(List<Integer> all, int from, int row, int column, int side) {
        if (row < 0 || row > 7 || column < 0 || column > 7) return false;
        int there = board[row * 8 + column] * side;
        if (there > 0) return false;
        all.add(from * 64 + row * 8 + column);
        return there == 0;
    }

    private void castle(List<Integer> all, int from) {
        int home = white ? 60 : 4, rook = (white ? 1 : -1) * ROOK, bit = white ? 1 : 4;
        if (from != home || attacked(home, !white)) return;
        if ((castles & bit) != 0 && board[home + 1] == 0 && board[home + 2] == 0 && board[home + 3] == rook
                && !attacked(home + 1, !white)) {
            all.add(from * 64 + home + 2);
        }
        if ((castles & bit * 2) != 0 && board[home - 1] == 0 && board[home - 2] == 0 && board[home - 3] == 0
                && board[home - 4] == rook && !attacked(home - 1, !white)) {
            all.add(from * 64 + home - 2);
        }
    }

    private int king(boolean ofWhite) {
        for (int i = 0; i < 64; i++) if (board[i] == (ofWhite ? KING : -KING)) return i;
        return -1;
    }

    private boolean attacked(int square, boolean byWhite) {
        if (square < 0) return false;
        int side = byWhite ? 1 : -1, row = square / 8, column = square % 8;
        for (int beside = -1; beside <= 1; beside += 2) {
            if (at(row + side, column + beside) == PAWN * side) return true;
        }
        for (int[] by : LEAPS) if (at(row + by[1], column + by[0]) == KNIGHT * side) return true;
        for (int i = 0; i < 8; i++) {
            for (int far = 1; far < 8; far++) {
                int there = at(row + LINES[i][1] * far, column + LINES[i][0] * far);
                if (there == 0) continue;
                if (there == 99) break;
                int piece = there * side;
                if (piece == QUEEN || piece == (i < 4 ? ROOK : BISHOP) || piece == KING && far == 1) return true;
                break;
            }
        }
        return false;
    }

    /** 99 beyond the board. */
    private int at(int row, int column) {
        return row < 0 || row > 7 || column < 0 || column > 7 ? 99 : board[row * 8 + column];
    }

    void play(int move) {
        int from = move / 64, to = move % 64, piece = board[from], kind = Math.abs(piece);
        quiet = kind == PAWN || board[to] != 0 ? 0 : quiet + 1;
        if (kind == PAWN && to == passed) board[to + (white ? 8 : -8)] = 0;
        passed = kind == PAWN && Math.abs(to - from) == 16 ? (from + to) / 2 : -1;
        if (kind == KING && Math.abs(to - from) == 2) {
            int rook = to > from ? from + 3 : from - 4, beside = to > from ? from + 1 : from - 1;
            board[beside] = board[rook];
            board[rook] = 0;
        }
        board[to] = kind == PAWN && (to < 8 || to >= 56) ? piece * QUEEN : piece;
        board[from] = 0;
        // a king or a rook that has left, or a rook taken at home, ends that castling
        for (int square : new int[] {from, to}) {
            if (square == 60) castles &= ~3;
            if (square == 63) castles &= ~1;
            if (square == 56) castles &= ~2;
            if (square == 4) castles &= ~12;
            if (square == 7) castles &= ~4;
            if (square == 0) castles &= ~8;
        }
        white = !white;
    }

    boolean check() {
        return attacked(king(white), !white);
    }

    int state() {
        if (moves().isEmpty()) return check() ? white ? BLACK_WON : WHITE_WON : DRAW;
        int minor = 0;
        for (int piece : board) {
            int kind = Math.abs(piece);
            if (kind == PAWN || kind == ROOK || kind == QUEEN) return quiet >= 100 ? DRAW : ON;
            if (kind == KNIGHT || kind == BISHOP) minor++;
        }
        return minor < 2 || quiet >= 100 ? DRAW : ON;
    }

    /**
     * A beginner's choice: often any move at all; otherwise it grabs the biggest thing in reach without
     * looking at what takes it back, and only now and then sees a mate.
     */
    int choose(Random random) {
        List<Integer> all = moves();
        if (all.isEmpty()) return -1;
        if (random.nextInt(100) < 35) return all.get(random.nextInt(all.size()));
        int best = all.get(0);
        double most = -1e9;
        for (int move : all) {
            double value = WORTH[Math.abs(board[move % 64])] + random.nextDouble() * 1.5;
            if (random.nextInt(100) < 25) {
                GameChess after = new GameChess(this);
                after.play(move);
                if (after.state() == (white ? WHITE_WON : BLACK_WON)) value += 100;
            }
            if (value > most) {
                most = value;
                best = move;
            }
        }
        return best;
    }

    /** How many games of so many half moves there are: the usual test of the rules. */
    long count(int depth) {
        if (depth == 0) return 1;
        long all = 0;
        for (int move : moves()) {
            GameChess after = new GameChess(this);
            after.play(move);
            all += after.count(depth - 1);
        }
        return all;
    }
}

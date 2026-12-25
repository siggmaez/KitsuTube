/*
 * KitsuTube (GPL-3.0). "Подземелье Mittens": a little role-playing game of the mod's own.
 * Walk about, light the lamps, find the secret, and meet what lives down here: every fight
 * can be won by force or ended kindly. Finishing it gives the "Игрок" badge.
 */
package cat.kitsune.tube;

import android.app.AlertDialog;
import android.app.Dialog;
import android.content.Context;
import android.content.SharedPreferences;
import android.graphics.Bitmap;
import android.graphics.BitmapFactory;
import android.graphics.Canvas;
import android.graphics.Paint;
import android.graphics.RectF;
import android.graphics.Typeface;
import android.view.MotionEvent;
import android.view.View;
import android.widget.EditText;
import android.widget.Toast;

import org.json.JSONObject;

import java.io.InputStream;
import java.io.OutputStream;
import java.net.HttpURLConnection;
import java.net.URL;
import java.util.ArrayList;
import java.util.List;
import java.util.Random;

final class Game extends View {

    private static final String SERVER = "https://kitsutube.sonic-nurali.workers.dev";
    private static final int WHITE = 0xFFF5F2FF, YELLOW = 0xFFFFD84A, AMBER = 0xFFFF9D2E, CYAN = 0xFF4FE3FF,
            RED = 0xFFFF4D6A, GREEN = 0xFF5CE08A, GREY = 0xFF77728F;

    // ---------------------------------------------------------------- the world

    // # wall  . floor  S save  N the old mouse  > on  < back  w switch  L lamp  G gate
    // c cracked wall  f fish  1 2 3 who waits there
    private static final String[][] ROOMS = {
            {"###########", "#.........#", "#..N......#", "#.........#", "#.....S...#", "#.........>",
                    "#.........#", "#..#...#..#", "#.........#", "#.........#", "###########"},
            {"###########", "#..L.L.L..#", "#.........#", "#..w.w.w..#", "#.........#", "<........G>",
                    "#........##", "#....1....#", "#.........#", "#.........#", "###########"},
            {"###########", "#......#f.#", "#..2...c..#", "#......####", "#.........#", "<.........>",
                    "#.........#", "#....S....#", "#.........#", "#.........#", "###########"},
            {"###########", "###.....###", "##.......##", "#....3....#", "#.........#", "<.........#",
                    "#.........#", "##.......##", "###..S..###", "###.....###", "###########"}};
    private static final String[] NAMES = {"Старый чердак", "Комната ламп", "Кладовая", "Лежанка"};

    private int room, x = 3, y = 5, faceX = 1, faceY;
    private int lamps, flags; // flags: 1,2,4 the three met; 8 fish taken; 16 wall broken
    private int hp = 20, xp, milk = 2, fish, kills;
    private int held = -1;
    private float walkWait;

    // ---------------------------------------------------------------- talking

    private final List<String> lines = new ArrayList<>();
    private Runnable after;
    private float typed;

    // ---------------------------------------------------------------- fighting

    private static final int WORLD = 0, MENU = 1, AIM = 2, DODGE = 3, TALK = 4, WON = 5, DEAD = 6;
    private int mode = WORLD;
    private int foe = -1, foeHp, calm, list = -1, turn;
    private float aim, clock, hurt, soulX, soulY, lastX, lastY, shake;

    private static final String[] FOES = {"Клубок Ворчун", "Пылесос Гудок", "Mittens"};
    private static final int[] HP = {30, 45, 80}, NEED = {2, 2, 3};
    private static final String[][] ACTS = {
            {"Осмотреть", "Распутать", "Дёрнуть нитку"},
            {"Осмотреть", "Похвалить", "Выключить"},
            {"Осмотреть", "Погладить", "Помурлыкать", "Дать рыбку"}};

    private static final class Shot {
        float x, y, vx, vy, r, warn;
        int look; // 0 a ball, 1 dust, 2 a fish, 3 a paw, 4 a paw's swipe
        float w, h, life = 9;
    }

    private final List<Shot> shots = new ArrayList<>();
    private final Random random = new Random();

    private final Paint paint = new Paint();
    private final GameMusic music = new GameMusic();
    private final SharedPreferences prefs;
    private final Dialog window;
    private Bitmap boss;
    private float unit = 1, height = 780, top = 36;
    private long before;

    private Game(Context c, Dialog window) {
        super(c);
        this.window = window;
        prefs = Style.prefs(c);
        paint.setTypeface(Typeface.create(Typeface.MONOSPACE, Typeface.BOLD));
        try (InputStream in = c.getAssets().open("kitsutube/game_boss.png")) {
            boss = BitmapFactory.decodeStream(in);
        } catch (Exception missing) {
            android.util.Log.w("KitsuTube", "game: " + missing);
        }
        setBackgroundColor(0xFF000000);
        setKeepScreenOn(true);
        load();
        if (prefs.getBoolean("game_won", false)) mode = WON;
        else if (!prefs.contains("game_room")) {
            say("* Ты — мышонок, провалившийся\n  под старый чердак.",
                    "* Крестовина — идти.\n  Кнопка А — говорить и смотреть.");
        }
    }

    static void open(Context c) {
        Dialog window = new Dialog(c, android.R.style.Theme_Black_NoTitleBar_Fullscreen);
        window.setContentView(new Game(c, window));
        if (window.getWindow() != null) {
            window.getWindow().setBackgroundDrawable(new android.graphics.drawable.ColorDrawable(0xFF000000));
            window.getWindow().setStatusBarColor(0xFF000000);
        }
        window.show();
    }

    // ---------------------------------------------------------------- saving

    private void save() {
        prefs.edit().putInt("game_room", room).putInt("game_x", x).putInt("game_y", y).putInt("game_lamps", lamps)
                .putInt("game_flags", flags).putInt("game_xp", xp).putInt("game_milk", milk)
                .putInt("game_fish", fish).putInt("game_kills", kills).apply();
    }

    private void load() {
        room = prefs.getInt("game_room", 0);
        x = prefs.getInt("game_x", 3);
        y = prefs.getInt("game_y", 5);
        lamps = prefs.getInt("game_lamps", 0);
        flags = prefs.getInt("game_flags", 0);
        xp = prefs.getInt("game_xp", 0);
        milk = prefs.getInt("game_milk", 2);
        fish = prefs.getInt("game_fish", 0);
        kills = prefs.getInt("game_kills", 0);
        hp = most();
        held = -1;
    }

    private void again() {
        SharedPreferences.Editor edit = prefs.edit();
        for (String key : new String[] {"room", "x", "y", "lamps", "flags", "xp", "milk", "fish", "kills", "won"}) {
            edit.remove("game_" + key);
        }
        edit.apply();
        load();
        mode = WORLD;
    }

    private int level() {
        return 1 + xp / 10;
    }

    private int most() {
        return 16 + 4 * level();
    }

    // ---------------------------------------------------------------- words

    private void say(String... text) {
        say(null, text);
    }

    private void say(Runnable then, String... text) {
        lines.clear();
        for (String line : text) lines.add(line);
        after = then;
        typed = 0;
        held = -1;
        if (mode != WORLD) mode = TALK;
    }

    private void next() {
        if (lines.isEmpty()) return;
        if (typed < lines.get(0).length()) {
            typed = lines.get(0).length();
            return;
        }
        lines.remove(0);
        typed = 0;
        if (!lines.isEmpty()) return;
        Runnable then = after;
        after = null;
        if (then != null) then.run();
    }

    // ---------------------------------------------------------------- walking

    private char at(int column, int row) {
        if (column < 0 || row < 0 || column > 10 || row > 10) return '#';
        char tile = ROOMS[room][row].charAt(column);
        if (tile == '1' && (flags & 1) != 0 || tile == '2' && (flags & 2) != 0 || tile == '3' && (flags & 4) != 0) {
            return '.';
        }
        if (tile == 'f' && (flags & 8) != 0 || tile == 'c' && (flags & 16) != 0) return '.';
        if (tile == 'G' && lamps == 7) return '.';
        return tile;
    }

    private void step(int dx, int dy) {
        faceX = dx;
        faceY = dy;
        char tile = at(x + dx, y + dy);
        if (tile != '.' && tile != '>' && tile != '<' && !(tile >= '1' && tile <= '3')) return;
        x += dx;
        y += dy;
        if (tile == '>') {
            room++;
            x = 1;
            y = 5;
        } else if (tile == '<') {
            room--;
            x = 9;
            y = 5;
        } else if (tile >= '1' && tile <= '3') {
            meet(tile - '1');
        }
    }

    private void use() {
        if (!lines.isEmpty()) {
            next();
            return;
        }
        int column = x + faceX, row = y + faceY;
        char tile = at(column, row);
        if (tile == 'N') {
            say("* Я старый мышь Пиксель.\n  Живу тут давно.",
                    "* Решётка в соседней комнате\n  откроется, когда горят\n  все три лампы.",
                    "* Крайние рычаги — добрые.\n  Средний только мешает.",
                    "* Не со всеми надо драться.\n  Поговори с ними.",
                    "* И говорят, в кладовой\n  одна стена треснула...");
        } else if (tile == 'S') {
            hp = most();
            save();
            say("* Тёплое блюдце молока\n  придаёт тебе решимости жить.", "* Игра сохранена. ОЗ " + hp + ".");
        } else if (tile == 'w') {
            // left: lamps 1 and 2, middle: 2 and 3, right: 3
            int which = (column - 3) / 2;
            lamps ^= which == 0 ? 3 : which == 1 ? 6 : 4;
            say(lamps == 7 ? "* Щёлк! Горят все три.\n  Решётка поднялась." : "* Щёлк.");
        } else if (tile == 'L') {
            say("* Лампа. Рычаги внизу\n  ею управляют.");
        } else if (tile == 'G') {
            say("* Решётка. Ей не хватает света.");
        } else if (tile == 'c') {
            flags |= 16;
            say("* Ты толкаешь треснувшую\n  стену. Она рассыпается!");
        } else if (tile == 'f') {
            flags |= 8;
            fish = 1;
            say("* Секрет! Ты нашёл РЫБКУ.\n  Кому-то она очень нужна.");
        }
    }

    // ---------------------------------------------------------------- fights

    private void meet(int who) {
        foe = who;
        foeHp = HP[who];
        calm = 0;
        turn = 0;
        list = -1;
        shots.clear();
        mode = TALK;
        say(() -> mode = MENU, who == 0 ? "* Клубок Ворчун катится навстречу!"
                : who == 1 ? "* Пылесос Гудок включился!" : "* Mittens открывает глаза.\n  Это её лежанка.");
    }

    private boolean kind() {
        return calm >= NEED[foe];
    }

    private void act(int which) {
        String text;
        if (which == 0) {
            text = foe == 0 ? "* Клубок: АТК 3. Весь в узлах,\n  оттого и ворчит."
                    : foe == 1 ? "* Гудок: АТК 4. Шумит,\n  потому что его не хвалят.\n  И шнур торчит из розетки."
                    : "* Mittens: АТК 4. Котёнок.\n  Голодная и неглаженая.";
        } else if (foe == 0) {
            if (which == 1) calm++;
            text = which == 1 ? "* Ты распутываешь узел.\n  Клубок вздыхает легче."
                    : "* Нитка натянулась.\n  Клубок ворчит громче.";
        } else if (foe == 1) {
            if (which == 1) {
                calm = Math.max(calm, 1);
                text = "* Ты хвалишь его мощный\n  мотор. Гудок смущён.";
            } else if (calm >= 1) {
                calm = 2;
                text = "* Гудок сам подставляет шнур.\n  Ему пора отдохнуть.";
            } else {
                text = "* Гудок не даётся.\n  Сначала бы его задобрить.";
            }
        } else if (which == 3) {
            if (fish > 0) {
                fish = 0;
                calm += 2;
                text = "* Mittens уплетает рыбку\n  и жмурится от счастья.";
            } else {
                text = "* Рыбки нет. Говорят,\n  она спрятана в кладовой.";
            }
        } else {
            calm++;
            text = which == 1 ? "* Ты гладишь Mittens.\n  Она тихо мурчит." : "* Ты мурчишь, как умеешь.\n  Mittens слушает.";
        }
        foeTurn(text);
    }

    private void item(int which) {
        if (which == 0 && milk > 0) {
            milk--;
            hp = Math.min(most(), hp + 10);
            foeTurn("* Ты пьёшь молочко. ОЗ " + hp + ".");
        } else if (which == 1 && fish > 0) {
            fish = 0;
            hp = most();
            foeTurn("* Ты съедаешь рыбку. ОЗ полные.");
        } else {
            list = -1;
        }
    }

    private void mercy(int which) {
        if (which == 1) {
            if (foe == 2) {
                foeTurn("* Убежать с лежанки некуда.");
                return;
            }
            // back a step, so the fight does not start again at once
            x = Math.max(1, x - faceX);
            y = Math.max(1, y - faceY);
            mode = WORLD;
            lines.clear();
            return;
        }
        if (!kind()) {
            foeTurn("* " + FOES[foe] + " ещё не готов\n  мириться.");
            return;
        }
        end(false);
    }

    private void strike(float where) {
        float miss = Math.abs(where - 0.5f) * 2;
        int damage = Math.max(1, Math.round((1 - miss) * (14 + 3 * level())));
        foeHp -= damage;
        shake = 0.4f;
        if (foeHp <= 0) {
            end(true);
            return;
        }
        calm = Math.max(0, calm - 1);
        foeTurn("* Удар! " + damage + " урона.");
    }

    private void end(boolean killed) {
        int who = foe;
        flags |= 1 << who;
        shots.clear();
        String text;
        if (killed) {
            kills++;
            int was = level();
            xp += who == 2 ? 20 : 10;
            text = "* " + FOES[who] + " больше не встанет.\n  Ты получил опыт"
                    + (level() > was ? ". УР " + level() + "!" : ".");
            if (level() > was) hp = most();
        } else {
            text = "* Ты пощадил. " + FOES[who] + "\n  уходит с миром.";
        }
        mode = TALK;
        if (who != 2) {
            say(() -> mode = WORLD, text);
            return;
        }
        String ending = kills == 0
                ? "* Mittens сворачивается рядом.\n  Ты никого не обидел —\n  и это был лучший путь."
                : "* На чердаке стало тише.\n  Может, слишком тихо...";
        say(() -> {
            mode = WON;
            prefs.edit().putBoolean("game_won", true).apply();
        }, text, ending);
    }

    private void foeTurn(String text) {
        list = -1;
        mode = TALK;
        say(() -> {
            mode = DODGE;
            clock = 0;
            turn++;
            soulX = 180;
            soulY = 365;
            shots.clear();
        }, text);
    }

    private Shot shot(int look, float sx, float sy, float vx, float vy, float r) {
        Shot s = new Shot();
        s.look = look;
        s.x = sx;
        s.y = sy;
        s.vx = vx;
        s.vy = vy;
        s.r = r;
        shots.add(s);
        return s;
    }

    private boolean every(float passed, float seconds) {
        return (int) (clock / seconds) != (int) ((clock - passed) / seconds);
    }

    private void attack(float passed) {
        // the arena is 40..320 across and 270..460 down
        if (foe == 0) {
            if (every(passed, 1.3f)) {
                shot(0, random.nextBoolean() ? 52 : 308, 282, 0, 60, 11).vx = 70 + random.nextInt(60);
            }
        } else if (foe == 1) {
            if (every(passed, 0.28f)) {
                boolean left = (int) (clock / 1.5f) % 2 == 0;
                shot(1, left ? 40 : 320, 280 + random.nextInt(170), left ? 120 : -120, 0, 6);
            }
        } else {
            int kind = turn % 3;
            if (kind == 1 && every(passed, 0.32f)) {
                shot(2, 55 + random.nextInt(250), 272, 0, 115 + random.nextInt(50), 8);
            } else if (kind == 2 && every(passed, 0.85f)) {
                Shot swipe = shot(4, 40, 270, 0, 0, 0);
                swipe.warn = 0.65f;
                swipe.life = 0.95f;
                if (random.nextBoolean()) {
                    swipe.w = 280;
                    swipe.h = 52;
                    swipe.y = Math.max(270, Math.min(408, soulY - 26));
                } else {
                    swipe.h = 190;
                    swipe.w = 60;
                    swipe.x = Math.max(40, Math.min(260, soulX - 30));
                }
            } else if (kind == 0 && every(passed, 1.2f)) {
                for (int i = 0; i < 6; i++) {
                    double angle = i * Math.PI / 3 + clock;
                    float cos = (float) Math.cos(angle), sin = (float) Math.sin(angle);
                    shot(3, soulX + cos * 95, soulY + sin * 95, -cos * 58, -sin * 58, 8).life = 2.4f;
                }
            }
        }
        for (int i = shots.size() - 1; i >= 0; i--) {
            Shot s = shots.get(i);
            s.x += s.vx * passed;
            s.y += s.vy * passed;
            s.life -= passed;
            if (s.look == 0) {
                s.vy += 170 * passed;
                if (s.y > 449) s.vy = -Math.abs(s.vy);
                if (s.x < 51 || s.x > 309) s.vx = -s.vx;
                if (s.life < 4) shots.remove(i);
            }
            boolean touched;
            if (s.look == 4) {
                s.warn -= passed;
                touched = s.warn <= 0 && soulX > s.x && soulX < s.x + s.w && soulY > s.y && soulY < s.y + s.h;
            } else {
                touched = Math.hypot(s.x - soulX, s.y - soulY) < s.r + 5;
            }
            if (touched && hurt <= 0) {
                hp -= foe == 0 ? 3 : 4;
                hurt = 1f;
                shake = 0.25f;
            }
            if (s.life <= 0 || s.x < 20 || s.x > 340 || s.y > 480 || s.y < 250) shots.remove(s);
        }
        if (hp <= 0) {
            mode = DEAD;
            shots.clear();
        } else if (clock > 6) {
            mode = MENU;
            shots.clear();
        }
    }

    // ---------------------------------------------------------------- time

    private void tick(float passed) {
        if (!lines.isEmpty()) typed += passed * 40;
        if (hurt > 0) hurt -= passed;
        if (shake > 0) shake -= passed;
        if (mode == WORLD && held >= 0 && lines.isEmpty()) {
            walkWait -= passed;
            if (walkWait <= 0) {
                walkWait = 0.17f;
                step(held == 0 ? -1 : held == 1 ? 1 : 0, held == 2 ? -1 : held == 3 ? 1 : 0);
            }
        }
        if (mode == AIM) {
            aim += passed * 0.85f;
            if (aim >= 1) strike(1);
        }
        if (mode == DODGE) {
            clock += passed;
            attack(passed);
        }
    }

    // ---------------------------------------------------------------- drawing

    private void box(Canvas c, float left, float upper, float right, float lower, int frame) {
        paint.setStyle(Paint.Style.FILL);
        paint.setColor(0xFF000000);
        c.drawRect(left, upper, right, lower, paint);
        paint.setStyle(Paint.Style.STROKE);
        paint.setStrokeWidth(3);
        paint.setColor(frame);
        c.drawRect(left, upper, right, lower, paint);
        paint.setStyle(Paint.Style.FILL);
    }

    private void fill(Canvas c, float left, float upper, float right, float lower, int colour) {
        paint.setStyle(Paint.Style.FILL);
        paint.setColor(colour);
        c.drawRect(left, upper, right, lower, paint);
    }

    private void write(Canvas c, String text, float left, float upper, float size, int colour, Paint.Align side) {
        paint.setColor(colour);
        paint.setTextSize(size);
        paint.setTextAlign(side);
        for (String line : text.split("\n")) {
            c.drawText(line, left, upper, paint);
            upper += size * 1.45f;
        }
    }

    /** A sprite written as letters: each is one square of the picture. */
    private void sprite(Canvas c, String[] art, float left, float upper, float size) {
        for (int row = 0; row < art.length; row++) {
            for (int column = 0; column < art[row].length(); column++) {
                char tone = art[row].charAt(column);
                if (tone == ' ') continue;
                int colour = tone == 'w' ? WHITE : tone == 'g' ? GREY : tone == 'p' ? 0xFFFF8FB0 : tone == 'k'
                        ? 0xFF15131F : tone == 'r' ? RED : tone == 'd' ? 0xFF4A4660 : tone == 'y' ? YELLOW : CYAN;
                fill(c, left + column * size, upper + row * size, left + (column + 1) * size,
                        upper + (row + 1) * size, colour);
            }
        }
    }

    private static final String[] MOUSE = {" pp  pp ", " pgggp  ", "  gggg  ", "  gkgk  ", "  ggpg  ",
            " gggggg ", " gwwwwg ", "  p  p  "};
    private static final String[] OLD = {" gg  gg ", " gwwwwg ", "  wkwk  ", "  wwpw  ", " wwwwww ",
            "  wwww y", " dddddd ", " d    d "};
    private static final String[] BALL = {"    rrrr    ", "  rrwrrrrr  ", " rrwrrrwwrr ", " rwrrrwrrrr ",
            "rrrkkrrkkrrr", "rrrwkrrkwrrr", "rrrrrrrrrrrr", "rwrrkkkkrrwr", " rwkrrrrkwr ", " rrwrrrwwrr ",
            "  rrwwwrrr  ", "    rrrr   r"};
    private static final String[] VAC = {"        gg  ", "       g  g ", "       g    ", "  dddddgd   ",
            " dwwddddgdd ", " dwkdwkddddd", " dddddddddd ", " dkkkkkkddd ", " dddddddddd ", "  kk    kk  ",
            " kkkk  kkkk "};

    private void world(Canvas c) {
        write(c, NAMES[room], 180, top + 6, 18, WHITE, Paint.Align.CENTER);
        float upper = top + 20;
        for (int row = 0; row <= 10; row++) {
            for (int column = 0; column <= 10; column++) {
                float left = 4 + column * 32, above = upper + row * 32;
                char tile = at(column, row);
                if (tile == '#' || tile == 'c') {
                    fill(c, left, above, left + 32, above + 32, 0xFF3B2F63);
                    fill(c, left + 2, above + 2, left + 30, above + 14, 0xFF4E3F80);
                    fill(c, left + 8, above + 18, left + 30, above + 30, 0xFF4E3F80);
                    if (tile == 'c') {
                        fill(c, left + 14, above + 3, left + 17, above + 18, 0xFF000000);
                        fill(c, left + 17, above + 16, left + 20, above + 29, 0xFF000000);
                    }
                    continue;
                }
                fill(c, left, above, left + 32, above + 32, (row + column) % 2 == 0 ? 0xFF15121F : 0xFF191526);
                if (tile == 'S') {
                    fill(c, left + 5, above + 18, left + 27, above + 26, GREY);
                    fill(c, left + 8, above + 16, left + 24, above + 20, WHITE);
                    write(c, "*", left + 16, above + 16, 22, YELLOW, Paint.Align.CENTER);
                } else if (tile == 'N') {
                    sprite(c, OLD, left, above, 4);
                } else if (tile == 'w') {
                    int which = (column - 3) / 2;
                    fill(c, left + 8, above + 20, left + 24, above + 28, GREY);
                    fill(c, left + (which == 1 ? 14 : 12), above + 6, left + (which == 1 ? 18 : 16), above + 22, AMBER);
                } else if (tile == 'L') {
                    boolean on = (lamps & 1 << ((column - 3) / 2)) != 0;
                    fill(c, left + 8, above + 6, left + 24, above + 24, on ? YELLOW : 0xFF3A3650);
                    fill(c, left + 12, above + 24, left + 20, above + 29, GREY);
                } else if (tile == 'G') {
                    for (int bar = 4; bar < 32; bar += 9) fill(c, left + bar, above, left + bar + 4, above + 32, GREY);
                } else if (tile == 'f') {
                    fish(c, left + 16, above + 16);
                } else if (tile == '1') {
                    sprite(c, BALL, left + 4, above + 4, 2);
                } else if (tile == '2') {
                    sprite(c, VAC, left + 4, above + 4, 2);
                } else if (tile == '3' && boss != null) {
                    c.drawBitmap(boss, null, new RectF(left - 8, above - 12, left + 40, above + 36), paint);
                }
            }
        }
        sprite(c, MOUSE, 4 + x * 32, upper + y * 32, 4);

        float words = upper + 362;
        if (!lines.isEmpty()) {
            box(c, 8, words, 352, words + 100, WHITE);
            write(c, shown(), 20, words + 30, 15, WHITE, Paint.Align.LEFT);
        } else {
            write(c, "УР " + level() + "   ОЗ " + hp + "/" + most() + "   МОЛОЧКО " + milk
                    + (fish > 0 ? "   РЫБКА" : ""), 180, words + 30, 14, WHITE, Paint.Align.CENTER);
        }
        float pad = padY();
        for (int i = 0; i < 4; i++) {
            float px = 92 + (i == 0 ? -52 : i == 1 ? 52 : 0), py = pad + (i == 2 ? -52 : i == 3 ? 52 : 0);
            box(c, px - 25, py - 25, px + 25, py + 25, held == i ? YELLOW : WHITE);
            write(c, i == 0 ? "◀" : i == 1 ? "▶" : i == 2 ? "▲" : "▼", px, py + 7, 20,
                    held == i ? YELLOW : WHITE, Paint.Align.CENTER);
        }
        paint.setStyle(Paint.Style.STROKE);
        paint.setStrokeWidth(4);
        paint.setColor(AMBER);
        c.drawCircle(280, pad, 34, paint);
        paint.setStyle(Paint.Style.FILL);
        write(c, "А", 280, pad + 10, 28, AMBER, Paint.Align.CENTER);
    }

    private float padY() {
        return Math.min(height - 110, top + 570);
    }

    private String shown() {
        String line = lines.get(0);
        return line.substring(0, Math.min(line.length(), (int) typed));
    }

    private void fish(Canvas c, float cx, float cy) {
        fill(c, cx - 8, cy - 5, cx + 6, cy + 5, CYAN);
        fill(c, cx + 6, cy - 2, cx + 9, cy + 2, CYAN);
        fill(c, cx + 9, cy - 6, cx + 12, cy + 6, CYAN);
        fill(c, cx - 5, cy - 2, cx - 2, cy + 1, 0xFF000000);
    }

    private void paw(Canvas c, float cx, float cy, float r, int colour) {
        paint.setColor(colour);
        c.drawCircle(cx, cy + r * 0.3f, r * 0.62f, paint);
        for (int i = -1; i <= 1; i++) c.drawCircle(cx + i * r * 0.68f, cy - r * (i == 0 ? 0.62f : 0.4f), r * 0.3f, paint);
    }

    private void fight(Canvas c) {
        float shift = shake > 0 ? (random.nextFloat() - 0.5f) * 8 : 0;
        if (foe == 2 && boss != null) {
            paint.setFilterBitmap(false);
            c.drawBitmap(boss, null, new RectF(100 + shift, top + 4, 260 + shift, top + 164), paint);
        } else {
            sprite(c, foe == 0 ? BALL : VAC, 120 + shift, top + 24, 10);
        }
        write(c, FOES[foe], 180, top + 192, 17, kind() ? YELLOW : WHITE, Paint.Align.CENTER);
        fill(c, 90, top + 202, 270, top + 210, 0xFF5A1826);
        fill(c, 90, top + 202, 90 + 180f * Math.max(0, foeHp) / HP[foe], top + 210, GREEN);

        if (mode == DODGE) {
            box(c, 40, 270, 320, 460, WHITE);
            for (Shot s : shots) {
                if (s.look == 0) {
                    sprite(c, BALL, s.x - 12, s.y - 12, 2);
                } else if (s.look == 1) {
                    fill(c, s.x - s.r, s.y - s.r, s.x + s.r, s.y + s.r, GREY);
                } else if (s.look == 2) {
                    fish(c, s.x, s.y);
                } else if (s.look == 3) {
                    paw(c, s.x, s.y, 11, AMBER);
                } else if (s.warn > 0) {
                    paint.setStyle(Paint.Style.STROKE);
                    paint.setStrokeWidth(2);
                    paint.setColor(RED);
                    c.drawRect(s.x + 2, s.y + 2, s.x + s.w - 2, s.y + s.h - 2, paint);
                    paint.setStyle(Paint.Style.FILL);
                } else {
                    fill(c, s.x + 2, s.y + 2, s.x + s.w - 2, s.y + s.h - 2, 0xFFB86A20);
                    paw(c, s.x + s.w / 2, s.y + s.h / 2, 22, WHITE);
                }
            }
            if (hurt <= 0 || (int) (hurt * 12) % 2 == 0) paw(c, soulX, soulY, 8, CYAN);
        } else {
            box(c, 14, 270, 346, 460, WHITE);
            if (mode == AIM) {
                for (int i = 0; i < 9; i++) {
                    fill(c, 30 + i * 37, 320, 32 + i * 37, 410, i == 4 ? YELLOW : 0xFF2E2A44);
                }
                fill(c, 30 + aim * 300 - 5, 305, 30 + aim * 300 + 5, 425, WHITE);
                write(c, "Нажми, когда полоска в центре", 180, 446, 13, GREY, Paint.Align.CENTER);
            } else if (mode == TALK && !lines.isEmpty()) {
                write(c, shown(), 28, 305, 15, WHITE, Paint.Align.LEFT);
            } else if (list < 0) {
                write(c, "* " + FOES[foe] + " ждёт." + (kind() ? "\n* Его можно пощадить." : ""), 28, 305, 15, WHITE,
                        Paint.Align.LEFT);
            } else {
                String[] choices = choices();
                for (int i = 0; i < choices.length; i++) {
                    write(c, "* " + choices[i], 40, 310 + i * 40, 18,
                            list == 3 && i == 0 && kind() ? YELLOW : WHITE, Paint.Align.LEFT);
                }
            }
        }
        write(c, "МЫШОНОК  УР " + level(), 16, 494, 14, WHITE, Paint.Align.LEFT);
        fill(c, 178, 482, 178 + most() * 3.2f, 496, 0xFF5A1826);
        fill(c, 178, 482, 178 + Math.max(0, hp) * 3.2f, 496, YELLOW);
        write(c, Math.max(0, hp) + "/" + most(), 346, 494, 13, WHITE, Paint.Align.RIGHT);
        String[] buttons = {"УДАР", "ДЕЙСТВИЕ", "ПРЕДМЕТ", "МИЛОСТЬ"};
        for (int i = 0; i < 4; i++) {
            int colour = mode == MENU && list == i ? YELLOW : AMBER;
            box(c, 8 + i * 87, 510, 90 + i * 87, 556, colour);
            write(c, buttons[i], 49 + i * 87, 538, 13, colour, Paint.Align.CENTER);
        }
    }

    private String[] choices() {
        if (list == 1) return ACTS[foe];
        if (list == 2) return new String[] {"Молочко x" + milk, fish > 0 ? "Рыбка x1" : "—"};
        return new String[] {"Пощадить", "Убежать"};
    }

    private void screen(Canvas c, String title, String text, String main, String other) {
        write(c, title, 180, top + 120, 30, mode == DEAD ? RED : YELLOW, Paint.Align.CENTER);
        write(c, text, 180, top + 180, 15, WHITE, Paint.Align.CENTER);
        box(c, 50, top + 320, 310, top + 376, AMBER);
        write(c, main, 180, top + 354, 17, AMBER, Paint.Align.CENTER);
        box(c, 50, top + 394, 310, top + 450, WHITE);
        write(c, other, 180, top + 428, 17, WHITE, Paint.Align.CENTER);
    }

    @Override
    protected void onDraw(Canvas c) {
        long now = System.nanoTime();
        float passed = before == 0 ? 0 : Math.min(0.05f, (now - before) / 1e9f);
        before = now;
        unit = Math.min(getWidth() / 360f, getHeight() / 660f);
        height = getHeight() / unit;
        tick(passed);
        c.save();
        c.translate((getWidth() - 360 * unit) / 2, 0);
        c.scale(unit, unit);
        paint.setStyle(Paint.Style.FILL);
        paint.setFilterBitmap(false);
        if (mode == WON) {
            screen(c, "ПОБЕДА", "Подземелье пройдено.\nЗабери значок «Игрок»\nдля своего канала.",
                    "ЗАБРАТЬ БЕЙДЖ", "ИГРАТЬ ЗАНОВО");
        } else if (mode == DEAD) {
            screen(c, "КОНЕЦ?", "Не сдавайся, мышонок.\nБлюдце молока тебя ждёт.", "ЕЩЁ РАЗ", "ВЫЙТИ");
        } else if (mode == WORLD) {
            world(c);
        } else if (foe >= 0) {
            fight(c);
        }
        c.restore();
        music.play(mode == WORLD || mode == WON || mode == DEAD ? GameMusic.WALK : GameMusic.FIGHT);
        postInvalidateOnAnimation();
    }

    @Override
    public void onWindowFocusChanged(boolean focused) {
        super.onWindowFocusChanged(focused);
        before = 0;
        if (!focused) {
            music.stop();
            held = -1;
        }
    }

    @Override
    protected void onDetachedFromWindow() {
        music.stop();
        super.onDetachedFromWindow();
    }

    // ---------------------------------------------------------------- fingers

    @Override
    public boolean onTouchEvent(MotionEvent e) {
        float tx = (e.getX() - (getWidth() - 360 * unit) / 2) / unit, ty = e.getY() / unit;
        int action = e.getActionMasked();
        if (action == MotionEvent.ACTION_UP || action == MotionEvent.ACTION_CANCEL) {
            held = -1;
            return true;
        }
        if (mode == DODGE) {
            // the soul moves as the finger does, so the finger need not cover it
            if (action == MotionEvent.ACTION_MOVE) {
                soulX = Math.max(49, Math.min(311, soulX + (tx - lastX) * 1.3f));
                soulY = Math.max(279, Math.min(451, soulY + (ty - lastY) * 1.3f));
            }
            lastX = tx;
            lastY = ty;
            return true;
        }
        if (mode == WORLD) {
            float pad = padY(), dx = tx - 92, dy = ty - pad;
            boolean onPad = Math.abs(dx) < 90 && Math.abs(dy) < 90;
            if (onPad) {
                int way = Math.abs(dx) > Math.abs(dy) ? (dx < 0 ? 0 : 1) : (dy < 0 ? 2 : 3);
                if (way != held) walkWait = 0;
                held = way;
            } else if (action == MotionEvent.ACTION_DOWN && (Math.hypot(tx - 280, ty - pad) < 50 || !lines.isEmpty())) {
                use();
            }
            return true;
        }
        if (action != MotionEvent.ACTION_DOWN) return true;
        if (mode == AIM) {
            strike(aim);
        } else if (mode == TALK) {
            next();
        } else if (mode == MENU) {
            menu(tx, ty);
        } else if (ty > top + 315 && ty < top + 382) {
            if (mode == WON) claim();
            else {
                load();
                mode = WORLD;
                lines.clear();
            }
        } else if (ty > top + 390 && ty < top + 455) {
            if (mode == WON) again();
            else window.dismiss();
        }
        return true;
    }

    private void menu(float tx, float ty) {
        if (ty > 500 && ty < 570) {
            int which = Math.max(0, Math.min(3, (int) ((tx - 8) / 87)));
            if (which == 0) {
                list = -1;
                aim = 0;
                mode = AIM;
            } else {
                list = list == which ? -1 : which;
            }
        } else if (list > 0 && ty > 285 && ty < 460) {
            int which = (int) ((ty - 285) / 40);
            if (which >= choices().length) return;
            if (list == 1) act(which);
            else if (list == 2) item(which);
            else mercy(which);
        }
    }

    // ---------------------------------------------------------------- the badge

    private void claim() {
        EditText name = new EditText(getContext());
        name.setHint("@юзернейм вашего канала");
        name.setSingleLine(true);
        new Sheet(getContext())
                .setTitle("Значок «Игрок»")
                .setView(name)
                .setPositiveButton("Получить", (d, w) -> send(name.getText().toString().trim()))
                .setNegativeButton("Отмена", null)
                .show();
    }

    private void send(String handle) {
        if (handle.isEmpty()) return;
        Context app = getContext().getApplicationContext();
        new Thread(() -> {
            String told;
            try {
                HttpURLConnection link = (HttpURLConnection) new URL(SERVER + "/claim").openConnection();
                link.setConnectTimeout(10000);
                link.setReadTimeout(15000);
                link.setRequestMethod("POST");
                link.setRequestProperty("User-Agent", "KitsuTube");
                link.setRequestProperty("content-type", "application/json");
                link.setDoOutput(true);
                try (OutputStream out = link.getOutputStream()) {
                    out.write(new JSONObject().put("handle", handle).toString().getBytes("UTF-8"));
                }
                boolean fine = link.getResponseCode() == 200;
                try (InputStream in = fine ? link.getInputStream() : link.getErrorStream()) {
                    JSONObject answer = new JSONObject(new String(in.readAllBytes(), "UTF-8"));
                    told = fine ? answer.getString("told") : answer.optString("error", "Не получилось");
                } finally {
                    link.disconnect();
                }
                if (fine) Badges.forget();
            } catch (Exception offline) {
                told = "Нет связи с сервером, попробуйте позже";
            }
            String text = told;
            post(() -> Toast.makeText(app, text, Toast.LENGTH_LONG).show());
        }, "kitsutube-claim").start();
    }
}

/*
 * KitsuTube (GPL-3.0). "Шахматы Mittens": a little role-playing game of the mod's own.
 * Thirteen halls inside a chess board: talk, riddles, a piece guarding door after door, and
 * Mittens, who will not let the game end, in the last one (see GameStory).
 * Every fight can be won by force or ended kindly. Finishing it gives the "Шах и мат" badge.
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

    private static final int LAST = GameStory.MAPS.length - 1;
    private static final String[][] ROOMS = GameStory.MAPS;

    private int room, x = 3, y = 5, faceX = 1, faceY;
    private int lamps, flags; // flags: bits 0-6 the guards met; 256 fish taken; 512 wall broken
    private int pages, solved, seen; // solved and seen: a bit for each hall
    private int step; // how far along the plates, the bells or the owl's questions
    private int hp = 20, xp, milk = 3, fish, kills;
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
    private float movedAt = -1;
    private int catPhase = 1;
    /** TEMPORARY, for testing: a button that leads straight to Mittens. Must be off in a release. */
    private static final boolean TEST_JUMP = true;
    // the box the paw flies in; in Mittens' fight it moves and changes shape
    private float bx0 = 40, by0 = 270, bx1 = 320, by1 = 460;
    private float time, flash, card;
    private int hits, sum;
    private static final int CHESS = 7;
    private GameChess chess;
    private int picked = -1;
    private float botWait;
    private String meow = "";

    /** A spark, or a number that floats up. */
    private static final class Bit {
        float x, y, vx, vy, life, size;
        int colour;
        String text;
    }

    private final List<Bit> bits = new ArrayList<>();

    private static final int PAWN = 0, KNIGHT = 1, BISHOP = 2, ROOK = 3, QUEEN = 4, KING = 5, CAT = 6;
    private static final String[] FOES = {"Пешка Пенни", "Конь Гарцун", "Слон Косой", "Босс: Ладья Бастион",
            "Босс: Ферзь Вельда", "Босс: Король Тихон", "Финальный босс: Mittens",
            "Пешечный патруль", "Дикий конь", "Слон-бродяга", "Пешки-близнецы", "Шахматные часы"};
    private static final int WILD = 7, TWINS = 10, CLOCK = 11;
    private static final int[] SHAPE = {0, 1, 2, 3, 4, 5, 0, 0, 1, 2, 0, 6};
    private static final int[] HP = {42, 52, 64, 165, 215, 275, 375, 32, 36, 40, 42, 48},
            NEED = {2, 2, 2, 3, 4, 4, 6, 1, 1, 1, 1, 2};
    private static final int[] TINT = {0xFF9FE08A, 0xFFE0A060, 0xFF8FB8FF, 0xFFB0A8C8, 0xFFFF7AD0, 0xFFFFD84A,
            0xFFFFFFFF, 0xFFC8E86A, 0xFFFF8A65, 0xFF80DEEA, 0xFFCE93D8, 0xFFE6C9A0};
    // the first is looking; "+" marks what calms
    private static final String[][] ACTS = {
            {"Осмотреть", "+Подбодрить", "Толкнуть"},
            {"Осмотреть", "Дёрнуть за гриву", "+Угостить сахаром"},
            {"Осмотреть", "+Уступить диагональ", "Встать поперёк"},
            {"Осмотреть", "Стучать по стене", "+Сделать рокировку"},
            {"Осмотреть", "+Похвалить корону", "Зайти с тыла", "+Поклониться"},
            {"Осмотреть", "Объявить шах", "+Предложить ничью", "+Поклониться"},
            {"Осмотреть", "+Погладить", "+Предложить ничью", "Дать рыбку"},
            {"Осмотреть", "+Скомандовать «вольно»", "Крикнуть"},
            {"Осмотреть", "+Почесать за ухом", "Свистнуть"},
            {"Осмотреть", "+Показать дорогу", "Дразнить"},
            {"Осмотреть", "+Похвалить обоих", "Похвалить одного"},
            {"Осмотреть", "+Остановить время", "Поторопить"}};
    private static final String[] LOOKS = {
            "* Пенни: АТК 3. Мечтает\n  дойти до конца доски.",
            "* Гарцун: АТК 3. Ходит\n  буквой Г. Сладкоежка.",
            "* Косой: АТК 3. Ходит только\n  наискосок. Не любит преград.",
            "* Бастион: АТК 4. Прямой\n  как башня. Ценит защиту.",
            "* Вельда: АТК 4. Ходит как\n  угодно. Любит почтение.",
            "* Тихон: АТК 4. Устал\n  от вечных шахов.",
            "* Mittens: АТК 4. Улыбается.\n  За ней ни одной проигранной\n  партии.",
            "* Патруль: АТК 3. Марширует\n  без приказа уже сто лет.",
            "* Дикий конь: АТК 3. Чешется.",
            "* Бродяга: АТК 3. Заблудился\n  на своей же диагонали.",
            "* Близнецы: АТК 3. Обидчивые.",
            "* Часы: АТК 3. Тикают. Очень\n  не любят спешку."};
    private static final String[] HELLO = {"* Пешка Пенни встала\n  на твоём пути!",
            "* Конь Гарцун бьёт копытом!", "* Слон Косой смотрит искоса.",
            "* Ладья Бастион загородила\n  весь проход.", "* Ферзь Вельда поправляет\n  корону.",
            "* Король Тихон нехотя\n  встаёт с трона.", "* Mittens улыбается.\n* «Мяу. Сыграем?»"};

    private static final class Shot {
        float x, y, vx, vy, r, warn, w, h, life = 9;
        int look; // 0-5 a chess piece, 6 a square or a lane that hurts, 7 a crown, 8 a bar, 9 a beam from her eyes
        int tone; // of a bar: 0 hurts, 1 hurts the moving, 2 hurts the still
        float angle, fire;
        boolean bounce, rises, aims;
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
        // the font in art/game_font.ttf, when one is put there
        Typeface letters = Typeface.create(Typeface.MONOSPACE, Typeface.BOLD);
        try {
            letters = Typeface.createFromAsset(c.getAssets(), "kitsutube/game_font.ttf");
        } catch (RuntimeException none) {
            android.util.Log.i("KitsuTube", "game: the system's font");
        }
        paint.setTypeface(letters);
        try (InputStream in = c.getAssets().open("kitsutube/game_boss.png")) {
            boss = BitmapFactory.decodeStream(in);
        } catch (Exception missing) {
            android.util.Log.w("KitsuTube", "game: " + missing);
        }
        setBackgroundColor(0xFF000000);
        setKeepScreenOn(true);
        load();
        if (prefs.getBoolean("saga_won", false)) mode = WON;
        else if (prefs.contains("saga_nick")) enter();
        else post(this::askName);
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

    private static final String[] KEPT = {"room", "x", "y", "lamps", "flags", "xp", "milk", "fish", "kills",
            "pages", "solved", "seen"};

    private void save() {
        int[] now = {room, x, y, lamps, flags, xp, milk, fish, kills, pages, solved, seen};
        SharedPreferences.Editor edit = prefs.edit();
        for (int i = 0; i < KEPT.length; i++) edit.putInt("saga_" + KEPT[i], now[i]);
        edit.apply();
    }

    private void load() {
        room = prefs.getInt("saga_room", 0);
        x = prefs.getInt("saga_x", 4);
        y = prefs.getInt("saga_y", 5);
        lamps = prefs.getInt("saga_lamps", 0);
        flags = prefs.getInt("saga_flags", 0);
        xp = prefs.getInt("saga_xp", 0);
        milk = prefs.getInt("saga_milk", 3);
        fish = prefs.getInt("saga_fish", 0);
        kills = prefs.getInt("saga_kills", 0);
        pages = prefs.getInt("saga_pages", 0);
        solved = prefs.getInt("saga_solved", 0);
        seen = prefs.getInt("saga_seen", 0);
        step = 0;
        hp = most();
        held = -1;
    }

    private void again() {
        SharedPreferences.Editor edit = prefs.edit();
        for (String key : KEPT) edit.remove("saga_" + key);
        edit.remove("saga_won").apply();
        load();
        mode = WORLD;
        lines.clear();
        askName();
    }

    /** The player's own name, or nothing when they would rather stay a mouse called Kroshka. */
    private String nick() {
        return prefs.getString("saga_nick", "");
    }

    /** The story speaks of the hero by the player's name. */
    private String voiced(String text) {
        String nick = nick();
        if (nick.isEmpty()) return text;
        return text.replaceAll("мышонок(?! Крошка)", java.util.regex.Matcher.quoteReplacement(nick))
                .replace("Крошка", nick);
    }

    /**
     * Asked once before a story begins. The channel's handle names the hero, and its avatar is taken
     * at once, to be ready for the edit at the end.
     */
    private void askName() {
        Context app = getContext().getApplicationContext();
        EditText name = new EditText(getContext());
        name.setHint("@юзернейм вашего канала");
        name.setSingleLine(true);
        name.setText(prefs.getString("saga_handle", ""));
        boolean[] given = {false};
        new Sheet(getContext())
                .setTitle("Как тебя зовут?")
                .setView(name)
                .setPositiveButton("Играть", (d, w) -> given[0] = true)
                .setNegativeButton("Без имени", null)
                .show()
                .setOnDismissListener(d -> {
                    String handle = given[0] ? name.getText().toString().trim() : "";
                    String nick = handle.replace("@", "").trim();
                    if (nick.length() > 14) nick = nick.substring(0, 14);
                    prefs.edit().putString("saga_nick", nick).putString("saga_handle", handle).apply();
                    GameEdit.picture(app).delete();
                    if (!handle.isEmpty()) {
                        new Thread(() -> GameEdit.fetch(app, handle), "kitsutube-face").start();
                    }
                    enter();
                });
    }

    /** TEMPORARY (see TEST_JUMP): into her room with every guard passed, at about the level of a full run. */
    private void jump() {
        lines.clear();
        shots.clear();
        held = -1;
        mode = WORLD;
        room = LAST;
        x = 5;
        y = 5;
        xp = Math.max(xp, 140);
        // the six guards on the way; the seventh bit is Mittens herself, who must be there
        flags = flags & ~64 | 63;
        solved &= ~(1 << 12 | 1 << 13);
        seen |= 1 << LAST;
        milk = Math.max(milk, 3);
        hp = most();
        prefs.edit().remove("saga_won").apply();
        save();
    }

    /** What is told on first coming into a hall. */
    private void enter() {
        step = 0;
        if ((seen & 1 << room) != 0) return;
        seen |= 1 << room;
        say(GameStory.ENTER[room]);
    }

    private int level() {
        return 1 + xp / 10;
    }

    /** Grows with levels, and with every guard passed, however it was passed. */
    private int most() {
        return 18 + 2 * level() + 3 * Integer.bitCount(flags & 127);
    }

    // ---------------------------------------------------------------- words

    private void say(String... text) {
        say(null, text);
    }

    private void say(Runnable then, String... text) {
        lines.clear();
        for (String line : text) lines.add(voiced(line));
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
        if (tile == 'E' && (flags & 1 << GameStory.GUARD[room]) != 0) return '.';
        if (tile == 'f' && (flags & 256) != 0 || tile == 'c' && (flags & 512) != 0) return '.';
        if (tile == 'p' && (pages & 1 << page(column, row)) != 0) return '.';
        // the bishops' gate answers to the lamps, every other to its own riddle
        if (tile == 'G' && (room == 5 ? lamps == 7 : (solved & 1 << room) != 0)) return '.';
        return tile;
    }

    /** Which page of the diary lies here: they are read in the order they are found. */
    private int page(int column, int row) {
        return row < 3 ? 0 : row < 6 ? 1 : 2;
    }

    private void step(int dx, int dy) {
        faceX = dx;
        faceY = dy;
        char tile = at(x + dx, y + dy);
        boolean plate = tile >= '1' && tile <= '4';
        if (tile != '.' && tile != '>' && tile != '<' && tile != 'E' && !plate) return;
        x += dx;
        y += dy;
        if (tile == '>' || tile == '<') {
            room += tile == '>' ? 1 : -1;
            x = tile == '>' ? 1 : room == 0 || room == 8 ? 9 : 8;
            y = 5;
            held = -1;
            enter();
            save();
            if (room > 0 && room < LAST) {
                // something always lies in wait on the way
                int wild = WILD + random.nextInt(FOES.length - WILD);
                if (lines.isEmpty()) meet(wild);
                else after = () -> meet(wild);
            }
        } else if (tile == 'E') {
            meet(GameStory.GUARD[room]);
        } else if (plate && (solved & 1 << room) == 0) {
            // the smith's order: 1, 3, 2, 4
            char wanted = "1324".charAt(step);
            step = tile == wanted ? step + 1 : tile == '1' ? 1 : 0;
            if (step == 4) {
                solved |= 1 << room;
                say("* Дзынь! Все подковы на месте.\n  Решётка поднялась.");
            } else {
                say(step > 0 ? "* Подкова звякнула. (" + step + " из 4)" : "* Глухо. Всё сначала.");
            }
        }
    }

    private void use() {
        if (!lines.isEmpty()) {
            next();
            return;
        }
        int column = x + faceX, row = y + faceY;
        char tile = at(column, row);
        if (tile == 'N' && room == 10) {
            say((solved & 1 << room) != 0 ? "* Ух-ху. Мудрый мышонок.\n  Проходи." : GameStory.ASKS[step]);
        } else if (tile == 'N') {
            String[] talk = GameStory.TALK[room].clone();
            talk[0] = "* [" + GameStory.WHO[room] + "]\n" + talk[0];
            say(talk);
        } else if (tile >= 'x' && tile <= 'z') {
            answer(tile - 'x');
        } else if (tile == 'S') {
            hp = most();
            save();
            say("* Тёплое блюдце молока\n  придаёт тебе решимости.", "* Игра сохранена. ОЗ " + hp + ".");
        } else if (tile == 'p') {
            int which = page(column, row);
            pages |= 1 << which;
            String[] read = GameStory.DIARY[which].clone();
            if (pages == 7) {
                solved |= 1 << room;
                String[] more = java.util.Arrays.copyOf(read, read.length + 1);
                more[read.length] = "* Все три страницы у тебя.\n  Решётка открылась.";
                read = more;
            }
            say(read);
        } else if (tile >= 'h' && tile <= 'j') {
            bell(tile - 'h');
        } else if (tile == 'w') {
            // left: lamps 1 and 2, middle: 2 and 3, right: 3
            int which = (column - 3) / 2;
            lamps ^= which == 0 ? 3 : which == 1 ? 6 : 4;
            say(lamps == 7 ? "* Щёлк! Горят все три.\n  Решётка поднялась." : "* Щёлк.");
        } else if (tile == 'L') {
            say("* Лампа. Рычаги внизу\n  ею управляют.");
        } else if (tile == 'G') {
            say(room == 2 ? "* Нужны три страницы дневника." : "* Решётка заперта.");
        } else if (tile == 'c') {
            flags |= 512;
            say("* Ты толкаешь треснувшую\n  стену. Она рассыпается!");
        } else if (tile == 'f') {
            flags |= 256;
            fish = 1;
            say("* Секрет! Ты нашёл РЫБКУ.\n  Кому-то она очень нужна.");
        }
    }

    private void bell(int which) {
        if ((solved & 1 << room) != 0) {
            say("* Бом-м. Просто красиво.");
            return;
        }
        // the owl's order: middle, left, right, middle, left
        int[] tune = {1, 0, 2, 1, 0};
        step = which == tune[step] ? step + 1 : which == tune[0] ? 1 : 0;
        String sound = which == 0 ? "Динь!" : which == 1 ? "Дон!" : "Бом!";
        if (step == tune.length) {
            solved |= 1 << room;
            say("* " + sound + " Мелодия звучит!\n  Решётка поднялась.");
        } else {
            say("* " + sound + (step > 0 ? " (" + step + " из 5)" : " ...не то. Сначала."));
        }
    }

    private void answer(int which) {
        if ((solved & 1 << room) != 0) return;
        if (which != GameStory.ANSWERS[step]) {
            step = 0;
            say("* Сова качает головой.\n  «Неверно. Сначала».");
        } else if (++step == GameStory.ANSWERS.length) {
            solved |= 1 << room;
            say("* «Ух-ху! Всё верно».\n  Решётка поднялась.");
        } else {
            say("* «Верно». Следующий вопрос:", GameStory.ASKS[step]);
        }
    }

    // ---------------------------------------------------------------- fights

    private void meet(int who) {
        foe = who;
        foeHp = HP[who];
        calm = 0;
        catPhase = 1;
        turn = 0;
        list = -1;
        shots.clear();
        bits.clear();
        held = -1;
        mode = TALK;
        flash = 0.5f;
        if (who == CAT && (solved & 1 << 12) != 0) {
            // the fight is already behind: only the game of chess is left
            foeHp = 0;
            startChess();
            return;
        }
        if (boss()) card = 1.8f;
        say(() -> mode = MENU, GameStory.HELLO[who]);
    }

    /** The name without "Босс:" before it. */
    private static String named(int who) {
        return FOES[who].substring(FOES[who].indexOf(':') + 1).trim();
    }

    private boolean boss() {
        return foe >= ROOK && foe <= CAT;
    }

    private boolean kind() {
        return calm >= NEED[foe];
    }

    private void act(int which) {
        String name = ACTS[foe][which];
        String text;
        if (which == 0) {
            text = LOOKS[foe];
        } else if (name.equals("Дать рыбку")) {
            if (fish > 0) {
                fish = 0;
                calm += 2;
                text = "* Mittens уплетает рыбку\n  и жмурится от счастья.";
            } else {
                text = "* Рыбки нет. Говорят,\n  она спрятана в башне.";
            }
        } else if (name.startsWith("+")) {
            calm++;
            text = "* " + name.substring(1) + "...\n  " + (kind() ? "Противник больше не злится." : "Кажется, это помогает.");
        } else {
            calm = Math.max(0, calm - 1);
            text = "* " + name + "...\n  Стало только хуже.";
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
            if (boss()) {
                foeTurn("* От босса не убежать.");
                return;
            }
            // back a step, so a guard's fight does not start again at once
            if (foe < WILD) {
                x = Math.max(1, x - faceX);
                y = Math.max(1, y - faceY);
            }
            mode = WORLD;
            lines.clear();
            return;
        }
        if (!kind()) {
            foeTurn("* " + named(foe) + " ещё не готов\n  мириться.");
            return;
        }
        end(false);
    }

    private void strike(float where) {
        float miss = Math.abs(where - 0.5f) * 2;
        int damage = Math.max(1, Math.round((1 - miss) * (8 + 2 * level())));
        sum += damage;
        shake = 0.2f;
        number(130 + hits * 50, top + 90, "-" + damage, miss < 0.2f ? YELLOW : WHITE);
        burst(150 + hits * 30, top + 100, miss < 0.2f ? YELLOW : RED, miss < 0.2f ? 18 : 7);
        if (++hits < 3) {
            aim = 0;
            return;
        }
        if (foe == CAT) {
            int third = HP[CAT] / 3;
            int floor = catPhase == 1 ? third * 2 : catPhase == 2 ? third : 0;
            sum = Math.min(sum, Math.min(HP[CAT] / 8, Math.max(0, foeHp - floor)));
        }
        foeHp -= sum;
        flash = 0.25f;
        if (foeHp <= 0) {
            foeHp = 0;
            end(true);
            return;
        }
        calm = Math.max(0, calm - 1);
        foeTurn("* Три удара! " + sum + " урона."
                + (boss() && foeHp < HP[foe] / 2 && foeHp + sum >= HP[foe] / 2
                ? "\n* " + named(foe) + " в ярости!" : ""));
    }

    private void number(float x, float y, String text, int colour) {
        Bit b = new Bit();
        b.x = x;
        b.y = y;
        b.vy = -38;
        b.life = 0.9f;
        b.text = text;
        b.colour = colour;
        bits.add(b);
    }

    private void burst(float x, float y, int colour, int many) {
        for (int i = 0; i < many; i++) {
            Bit b = new Bit();
            double angle = random.nextDouble() * Math.PI * 2;
            float speed = 30 + random.nextInt(110);
            b.x = x;
            b.y = y;
            b.vx = (float) Math.cos(angle) * speed;
            b.vy = (float) Math.sin(angle) * speed;
            b.life = 0.3f + random.nextFloat() * 0.5f;
            b.size = 2 + random.nextInt(4);
            b.colour = colour;
            bits.add(b);
        }
    }

    // ------------------------------------------------------------ the game of chess

    private void startChess() {
        solved |= 1 << 12;
        shots.clear();
        mode = TALK;
        say(() -> {
            chess = new GameChess();
            picked = -1;
            botWait = 0;
            meow = "«Ты белыми. Ходи».";
            flash = 0.6f;
            mode = CHESS;
        }, "* ЧЕТВЁРТЫЙ ЭТАП.", "* «Хватит драться. Настоящая\n  партия — вот она».",
                "* «Поставь мне мат — и я\n  отпущу всех».",
                "* Нажми фигуру, потом клетку.\n  Проиграешь — начнём снова.");
    }

    private void moved() {
        int state = chess.state();
        if (state == GameChess.ON) return;
        if (state == GameChess.WHITE_WON) {
            boolean killed = (solved & 1 << 13) != 0;
            mode = TALK;
            say(() -> {
            }, "* МАТ! Ты выиграл партию.");
            // a moment to see the mate, then the edit starts by itself
            editing = true;
            music.stop();
            postDelayed(() -> reel(() -> finish(killed)), 1200);
            return;
        }
        mode = TALK;
        say(() -> {
            chess = new GameChess();
            picked = -1;
            mode = CHESS;
        }, state == GameChess.BLACK_WON ? "* «Мат! Мяу. Ещё разок?»" : "* «Ничья? Не считается.\n  Ещё разок».");
    }

    private void touchBoard(float tx, float ty) {
        float upper = top + 112;
        if (ty > upper + 372 && ty < upper + 424) {
            chess = new GameChess();
            picked = -1;
            botWait = 0;
            meow = "«Сначала так сначала».";
            return;
        }
        int column = (int) Math.floor((tx - 12) / 42), row = (int) Math.floor((ty - upper) / 42);
        if (!chess.white || column < 0 || column > 7 || row < 0 || row > 7) return;
        int square = row * 8 + column;
        if (picked >= 0 && chess.moves().contains(picked * 64 + square)) {
            if (chess.board[square] != 0) burst(33 + column * 42, upper + 21 + row * 42, 0xFFB05CFF, 14);
            chess.play(picked * 64 + square);
            picked = -1;
            botWait = 0.8f;
            moved();
        } else {
            picked = chess.board[square] > 0 ? square : -1;
        }
    }

    private static final String[] MEOWS = {"«Мур. Твой ход».", "«Хм-м... а вот так».", "«Не зевай, пищалка».",
            "«Ой. Я так и хотела».", "«Лапка сама пошла».", "«Думаю... всё, придумала»."};

    private void botMoves() {
        int move = chess.choose(random);
        if (move < 0) return;
        float upper = top + 112;
        if (chess.board[move % 64] != 0) {
            burst(33 + move % 64 % 8 * 42, upper + 21 + move % 64 / 8 * 42, WHITE, 14);
            shake = 0.2f;
        }
        chess.play(move);
        meow = chess.check() ? "«Шах!»" : MEOWS[random.nextInt(MEOWS.length)];
        moved();
    }

    private void drawBoard(Canvas c) {
        float upper = top + 112;
        if (boss != null) c.drawBitmap(boss, null, new RectF(14, top + 4, 94, top + 84), paint);
        write(c, "ЭТАП 4: ПАРТИЯ", 224, top + 28, 17, YELLOW, Paint.Align.CENTER);
        write(c, meow, 224, top + 62, 14, WHITE, Paint.Align.CENTER);
        List<Integer> open = picked >= 0 ? chess.moves() : null;
        for (int square = 0; square < 64; square++) {
            float left = 12 + square % 8 * 42, above = upper + square / 8 * 42;
            fill(c, left, above, left + 42, above + 42,
                    square == picked ? AMBER : (square / 8 + square % 8) % 2 == 0 ? 0xFFB6ABD6 : 0xFF6A5E90);
            int there = chess.board[square];
            if (there != 0) {
                piece(c, Math.abs(there) - 1, left + 3, above + 3, 3, there > 0 ? WHITE : 0xFF1C1228);
            }
            if (open != null && open.contains(picked * 64 + square)) {
                paint.setColor(0xCC4FE3FF);
                c.drawCircle(left + 21, above + 21, there != 0 ? 12 : 7, paint);
            }
        }
        write(c, chess.white ? chess.check() ? "ШАХ! Спасай короля" : "Твой ход (белые)" : "Mittens думает...",
                180, upper + 362, 15, chess.check() ? RED : WHITE, Paint.Align.CENTER);
        box(c, 90, upper + 376, 270, upper + 420, AMBER);
        write(c, "НАЧАТЬ СНАЧАЛА", 180, upper + 404, 14, AMBER, Paint.Align.CENTER);
    }

    private void end(boolean killed) {
        shots.clear();
        if (foe == CAT) {
            // beaten or calmed, she still wants her game
            if (killed) solved |= 1 << 13;
            startChess();
            return;
        }
        finish(killed);
    }

    private void finish(boolean killed) {
        int who = foe;
        if (who < WILD) flags |= 1 << who;
        shots.clear();
        List<String> told = new ArrayList<>();
        int was = level();
        if (killed) {
            kills++;
            xp += who >= WILD ? 5 : who >= ROOK ? 20 : 10;
            for (String line : GameStory.BEATEN[who]) told.add(line);
            told.add("* Ты получил опыт" + (level() > was ? ". УР " + level() + "!" : "."));
            if (level() > was) hp = most();
        } else {
            told.add("* Ты пощадил. " + named(who) + "\n  больше не сердится.");
            for (String line : GameStory.SPARED[who]) told.add(line);
        }
        if (who >= WILD && milk < 5 && random.nextBoolean()) {
            milk++;
            told.add("* Кто-то обронил молочко!\n  Теперь его " + milk + ".");
        }
        mode = TALK;
        if (who != CAT) {
            say(() -> {
                mode = WORLD;
                save();
            }, told.toArray(new String[0]));
            return;
        }
        for (String line : kills == 0 ? GameStory.PEACE : GameStory.WAR) told.add(line);
        say(() -> {
            mode = WON;
            prefs.edit().putBoolean("saga_won", true).apply();
        }, told.toArray(new String[0]));
    }

    private void foeTurn(String text) {
        list = -1;
        mode = TALK;
        String[] said = {text};
        if (foe == CAT) {
            // a phase follows her health, or how far she has been calmed
            int byHealth = foeHp > HP[CAT] / 3 * 2 ? 1 : foeHp > HP[CAT] / 3 ? 2 : 3;
            int phase = Math.max(catPhase, Math.max(byHealth, 1 + Math.min(2, calm / 2)));
            if (phase > catPhase) {
                catPhase = phase;
                hp = Math.min(most(), hp + 12);
                flash = 0.4f;
                said = new String[] {text, phase == 2 ? "* ФАЗА 2. «Разогрелись?\n  Теперь всерьёз»."
                        : "* ФАЗА 3. «Всё. Играю\n  всеми фигурами сразу».", "* Передышка: +12 ОЗ."};
            } else if (turn == 0) {
                said = new String[] {text, "* Белое — обходи.\n  Голубое — замри.",
                        "* Рыжее — двигайся.\n  Луч из глаз — уйди с линии."};
            } else {
                said = new String[] {text, GameStory.TAUNTS[turn % GameStory.TAUNTS.length]};
            }
        }
        say(() -> {
            mode = DODGE;
            clock = 0;
            turn++;
            bx0 = 40;
            by0 = 270;
            bx1 = 320;
            by1 = 460;
            soulX = 180;
            soulY = 365;
            movedAt = -1;
            shots.clear();
        }, said);
    }

    private Shot shot(int look, float sx, float sy, float vx, float vy) {
        Shot s = new Shot();
        s.look = look;
        s.x = sx;
        s.y = sy;
        s.vx = vx;
        s.vy = vy;
        s.r = look == PAWN ? 7 : 9;
        shots.add(s);
        return s;
    }

    /** A piece thrown from (sx, sy) at where the paw is now. */
    private Shot throwAt(int look, float sx, float sy, float speed) {
        float dx = soulX - sx, dy = soulY - sy, far = Math.max(1, (float) Math.hypot(dx, dy));
        return shot(look, sx, sy, dx / far * speed, dy / far * speed);
    }

    /** A patch of the board that hurts after a warning: a square, or a whole lane. */
    private void patch(float left, float upper, float wide, float tall, float warn) {
        Shot s = shot(6, Math.max(40, Math.min(320 - wide, left)), Math.max(270, Math.min(460 - tall, upper)), 0, 0);
        s.w = wide;
        s.h = tall;
        s.warn = warn;
        s.life = warn + 0.3f;
    }

    /** A knight's move to where the paw is, or an L away from it. */
    private void fork(float warn) {
        float dx = 0, dy = 0;
        if (random.nextInt(3) > 0) {
            boolean wide = random.nextBoolean();
            dx = (random.nextBoolean() ? 1 : -1) * (wide ? 80 : 40);
            dy = (random.nextBoolean() ? 1 : -1) * (wide ? 40 : 80);
        }
        patch(soulX - 22 + dx, soulY - 22 + dy, 44, 44, warn);
    }

    /** A row of pawns coming down with one gap in it. */
    private void wall(float speed) {
        int gap = random.nextInt(8);
        for (int i = 0; i < 10; i++) {
            if (i != gap && i != gap + 1 && i != gap + 2) shot(PAWN, 54 + i * 28, 272, 0, speed);
        }
    }

    private void lane(boolean across, float warn) {
        if (across) patch(40, soulY - 17, 280, 34, warn);
        else patch(soulX - 17, 270, 34, 190, warn);
    }

    private boolean every(float passed, float seconds) {
        // everything comes a little more often than written
        seconds *= 0.85f;
        return (int) (clock / seconds) != (int) ((clock - passed) / seconds);
    }

    private void pattern(float passed) {
        // the arena is 40..320 across and 270..460 down
        boolean left = random.nextBoolean();
        // a boss below half its health plays faster
        float rage = boss() && foeHp < HP[foe] / 2 ? 0.75f : 1f;
        // golden crowns: catch one to hurt back while dodging
        if (foe != CAT && every(passed, 2.1f)) {
            Shot crown = shot(7, 60 + random.nextInt(240), 290 + random.nextInt(150), 0, 0);
            crown.life = 2.2f;
        }
        switch (foe) {
            case PAWN:
                if (every(passed, 0.5f)) shot(PAWN, 55 + random.nextInt(250), 272, 0, 85).rises = turn > 1;
                break;
            case KNIGHT:
                if (every(passed, 0.75f)) fork(0.65f);
                break;
            case BISHOP:
                if (every(passed, 1.1f)) {
                    Shot s = shot(BISHOP, left ? 52 : 308, 280, left ? 85 : -85, 85);
                    s.bounce = true;
                    s.life = 4.5f;
                }
                break;
            case ROOK:
                if (every(passed, 0.62f * rage)) lane((int) (clock / (0.62f * rage)) % 2 == 0, 0.55f);
                if (every(passed, 1.1f * rage)) shot(ROOK, left ? 42 : 318, 290 + random.nextInt(160), left ? 150 : -150, 0);
                if (rage < 1 && every(passed, 1.3f)) fork(0.6f);
                break;
            case QUEEN:
                if (every(passed, 1.0f * rage)) {
                    float from = 70 + random.nextInt(220);
                    for (int i = 0; i < 8; i++) {
                        double angle = i * Math.PI / 4 + clock * 0.7;
                        shot(i % 2 == 0 ? QUEEN : PAWN, from, 300, (float) Math.cos(angle) * 100,
                                (float) Math.sin(angle) * 100);
                    }
                }
                if (every(passed, 0.7f * rage)) throwAt(BISHOP, left ? 48 : 312, 276, 130);
                if (rage < 1 && every(passed, 1.5f)) lane(left, 0.6f);
                break;
            case KING:
                if (every(passed, 1.15f * rage)) wall(92);
                if (every(passed, 2.6f)) {
                    Shot s = shot(KING, 180, 280, 0, 30);
                    s.aims = true;
                    s.life = 3.2f;
                }
                if (every(passed, 1.6f * rage)) lane(false, 0.7f);
                if (rage < 1 && every(passed, 0.9f)) fork(0.6f);
                break;
            case WILD:
                if (every(passed, 0.55f)) shot(PAWN, left ? 44 : 316, 280 + random.nextInt(170), left ? 95 : -95, 0);
                break;
            case 8:
                if (every(passed, 0.9f)) fork(0.65f);
                if (every(passed, 1.3f)) throwAt(KNIGHT, left ? 48 : 312, 276, 95);
                break;
            case 9:
                if (every(passed, 0.95f)) {
                    Shot s = shot(BISHOP, 60 + random.nextInt(240), 280, left ? 75 : -75, 75);
                    s.bounce = true;
                    s.life = 3.5f;
                }
                break;
            case TWINS:
                if (every(passed, 0.8f)) {
                    float line = 285 + random.nextInt(150);
                    shot(PAWN, 44, line, 90, 0);
                    shot(PAWN, 316, 730 - line, -90, 0);
                }
                break;
            case CLOCK:
                // the hands go round: a ray of pawns that turns
                if (every(passed, 0.16f)) {
                    double angle = clock * 1.5;
                    shot(PAWN, 180, 365, (float) Math.cos(angle) * 105, (float) Math.sin(angle) * 105);
                    if (clock < 0.4f) hurt = Math.max(hurt, 0.8f);
                }
                break;
            default:
                catAttack(passed);
        }
    }

    /** A bar of pieces crossing the box. */
    private void bar(float x, float y, float w, float h, float vx, float vy, int tone, float life) {
        Shot s = shot(8, x, y, vx, vy);
        s.w = w;
        s.h = h;
        s.tone = tone;
        s.life = life;
    }

    /** White: two bars with a way between them, coming down. */
    private void passage(float at, float wide, float speed) {
        float from = at - wide / 2, to = at + wide / 2;
        bar(bx0, by0 - 14, from - bx0, 14, 0, speed, 0, (by1 - by0 + 20) / speed);
        bar(to, by0 - 14, bx1 - to, 14, 0, speed, 0, (by1 - by0 + 20) / speed);
    }

    /** Blue or orange: a sheet across the whole box, which cannot be walked round. */
    private void sweep(boolean fromLeft, int tone, float speed) {
        bar(fromLeft ? bx0 - 18 : bx1, by0, 18, by1 - by0, fromLeft ? speed : -speed, 0, tone,
                (bx1 - bx0 + 30) / speed);
    }

    /** Her head at an edge: it charges, showing where it looks, then fires along the whole line. */
    private void eyes(float x, float y, double angle, float charge) {
        Shot s = shot(9, x, y, 0, 0);
        s.angle = (float) angle;
        s.warn = charge;
        s.fire = 0.4f;
        s.life = charge + s.fire;
    }

    private static final float[] WAYS = {0.5f, 0.25f, 0.5f, 0.75f, 0.5f, 0.2f, 0.8f, 0.5f};

    /**
     * Three phases, three games in each, every one in a fixed order, so the rhythm can be learnt.
     * White is to be got round, blue waited out, orange run through, and her eyes stepped out of.
     */
    private void catAttack(float passed) {
        int game = Math.max(0, turn - 1) % 3;
        float beat = catPhase == 1 ? 1.45f : catPhase == 2 ? 1.2f : 1.0f;
        int n = (int) (clock / (beat * 0.85f)); // the number of the beat being played
        boolean now = clock < passed * 1.5f || every(passed, beat);
        float speed = catPhase == 1 ? 95 : catPhase == 2 ? 120 : 140;
        float wide = bx1 - bx0, high = by1 - by0;

        // the box: narrower, then wandering
        float cx = 180, cy = 365, hw = 140, hh = 95;
        if (catPhase == 2) {
            hw = game == 0 ? 95 : 120;
            if (game == 2) cx = 180 + (float) Math.sin(clock * 0.9f) * 30;
        } else if (catPhase == 3) {
            hw = 90 + (float) Math.sin(clock * 1.3f) * 20;
            hh = 80 + (float) Math.cos(clock * 1.1f) * 14;
            cx = 180 + (float) Math.sin(clock * 0.8f) * 45;
        }
        float ease = Math.min(1, passed * 4);
        bx0 += (cx - hw - bx0) * ease;
        bx1 += (cx + hw - bx1) * ease;
        by0 += (cy - hh - by0) * ease;
        by1 += (cy + hh - by1) * ease;
        soulX = Math.max(bx0 + 9, Math.min(bx1 - 9, soulX));
        soulY = Math.max(by0 + 9, Math.min(by1 - 9, soulY));
        if (!now || clock > 8.6f) return;

        float way = bx0 + 40 + (wide - 80) * WAYS[n % WAYS.length];
        float gap = catPhase == 1 ? 66 : catPhase == 2 ? 56 : 48;
        float row = by0 + high * (n % 3 == 0 ? 0.25f : n % 3 == 1 ? 0.5f : 0.75f);
        float column = bx0 + wide * (n % 3 == 0 ? 0.3f : n % 3 == 1 ? 0.7f : 0.5f);
        boolean left = n % 2 == 0;
        if (game == 0) {
            // walls with a way through; later a blue or orange sheet between them
            if (catPhase == 1 || n % 2 == 0) passage(way, gap, speed);
            else sweep(n % 4 == 1, n % 4 == 1 ? 1 : 2, speed + 30);
        } else if (game == 1) {
            // stand, run, stand, run
            sweep(left, n % 2 == 0 ? 1 : 2, speed + 25);
            if (catPhase >= 2 && n % 2 == 1) eyes(left ? bx0 - 14 : bx1 + 14, row, left ? 0 : Math.PI, 0.9f);
            if (catPhase == 3 && n % 3 == 2) passage(way, 60, speed);
        } else {
            // her eyes: along a row, then a column, then both, then across the corners
            eyes(left ? bx0 - 14 : bx1 + 14, row, left ? 0 : Math.PI, 0.95f);
            if (catPhase >= 2) eyes(column, by0 - 14, Math.PI / 2, 0.95f);
            if (catPhase == 3 && n % 2 == 1) {
                eyes(bx0 - 6, by0 - 6, Math.atan2(high, wide), 0.95f);
                if (n % 4 == 3) sweep(left, 1, speed);
            }
        }
    }

    private boolean moving() {
        return movedAt >= 0 && time - movedAt < 0.15f;
    }

    private void attack(float passed) {
        pattern(passed);
        for (int i = shots.size() - 1; i >= 0; i--) {
            Shot s = shots.get(i);
            s.life -= passed;
            boolean touched;
            if (s.look == 6) {
                s.warn -= passed;
                touched = s.warn <= 0 && soulX > s.x && soulX < s.x + s.w && soulY > s.y && soulY < s.y + s.h;
            } else if (s.look == 8) {
                s.x += s.vx * passed;
                s.y += s.vy * passed;
                boolean over = soulX + 5 > s.x && soulX - 5 < s.x + s.w && soulY + 5 > s.y && soulY - 5 < s.y + s.h
                        && soulY > by0 && soulY < by1;
                touched = over && (s.tone == 0 || s.tone == 1 && moving() || s.tone == 2 && !moving());
            } else if (s.look == 9) {
                s.warn -= passed;
                double sin = Math.sin(s.angle), cos = Math.cos(s.angle);
                double off = Math.abs(-sin * (soulX - s.x) + cos * (soulY - s.y));
                double along = cos * (soulX - s.x) + sin * (soulY - s.y);
                if (s.warn <= 0 && s.warn + passed > 0) shake = 0.15f;
                touched = s.warn <= 0 && off < 16 && along > 0;
            } else if (s.look == 7) {
                if (Math.hypot(s.x - soulX, s.y - soulY) < 15) {
                    int back = 4 + level();
                    foeHp = Math.max(1, foeHp - back);
                    number(180, top + 90, "-" + back, YELLOW);
                    burst(s.x, s.y, YELLOW, 16);
                    shots.remove(i);
                    continue;
                }
                touched = false;
            } else {
                if (s.aims) {
                    float dx = soulX - s.x, dy = soulY - s.y, far = Math.max(1, (float) Math.hypot(dx, dy));
                    s.vx = dx / far * 42;
                    s.vy = dy / far * 42;
                }
                s.x += s.vx * passed * (boss() ? 1.2f : 1.15f);
                s.y += s.vy * passed * (boss() ? 1.2f : 1.15f);
                if (s.bounce) {
                    if (s.x < 50 && s.vx < 0 || s.x > 310 && s.vx > 0) s.vx = -s.vx;
                    if (s.y < 280 && s.vy < 0 || s.y > 450 && s.vy > 0) s.vy = -s.vy;
                }
                if (s.rises && s.y > 440) {
                    // a pawn that reaches the end becomes a queen and turns back at the paw
                    s.rises = false;
                    s.look = QUEEN;
                    float dx = soulX - s.x, dy = soulY - s.y, far = Math.max(1, (float) Math.hypot(dx, dy));
                    s.vx = dx / far * 100;
                    s.vy = dy / far * 100;
                }
                touched = Math.hypot(s.x - soulX, s.y - soulY) < s.r + 4;
            }
            if (touched && hurt <= 0) {
                int cost = boss() ? 6 : 4;
                hp -= cost;
                hurt = 0.8f;
                shake = 0.3f;
                flash = 0.18f;
                burst(soulX, soulY, RED, 14);
                number(soulX, soulY - 10, "-" + cost, RED);
            }
            if (s.life <= 0 || s.look < 8 && (s.x < 20 || s.x > 340 || s.y > 480 || s.y < 250)) shots.remove(i);
        }
        if (hp <= 0) {
            mode = DEAD;
            shots.clear();
        } else if (clock > (foe == CAT ? 10f : boss() ? 8.5f : 5.5f)) {
            mode = MENU;
            shots.clear();
        }
    }

    // ---------------------------------------------------------------- time

    private void tick(float passed) {
        time += passed;
        if (flash > 0) flash -= passed;
        if (card > 0) card -= passed;
        for (int i = bits.size() - 1; i >= 0; i--) {
            Bit b = bits.get(i);
            b.x += b.vx * passed;
            b.y += b.vy * passed;
            if (b.text == null) b.vy += 90 * passed;
            if ((b.life -= passed) <= 0) bits.remove(i);
        }
        if (mode == CHESS && !chess.white && (botWait -= passed) <= 0) botMoves();
        if (!lines.isEmpty()) typed += passed * 40;
        if (hurt > 0) hurt -= passed;
        if (shake > 0) shake -= passed;
        if (mode == WORLD && held >= 0 && lines.isEmpty()) {
            walkWait -= passed;
            if (walkWait <= 0) {
                walkWait = 0.17f;
                int fromX = x, fromY = y, fromRoom = room;
                step(held == 0 ? -1 : held == 1 ? 1 : 0, held == 2 ? -1 : held == 3 ? 1 : 0);
                if (room == fromRoom && (x != fromX || y != fromY)) burst(20 + fromX * 32, top + 46 + fromY * 32, GREY, 3);
            }
        }
        if (mode == AIM) {
            aim += passed * (1.15f + 0.25f * hits + (boss() ? 0.2f : 0));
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
    private static final String[] OWL = {" g    g ", " gggggg ", "gyyggyyg", "gykggkyg", " ggyygg ",
            " gwwwwg ", " gwwwwg ", "  y  y  "};
    private static final String[] OLD = {" gg  gg ", " gwwwwg ", "  wkwk  ", "  wwpw  ", " wwwwww ",
            "  wwww y", " dddddd ", " d    d "};
    // the pieces: # is the piece's colour, k the eyes, o a darker part
    private static final String[][] PIECES = {
            {"            ", "    ####    ", "   ######   ", "   #k##k#   ", "   ######   ", "    ####    ",
                    "     ##     ", "    ####    ", "    ####    ", "   ######   ", "  oooooooo  ", "  ########  "},
            {"      ##    ", "    #####   ", "   ####k##  ", "  ########  ", " #########  ", " ##o  ####  ",
                    "     #####  ", "    #####   ", "   ######   ", "   ######   ", "  oooooooo  ", "  ########  "},
            {"     ##     ", "    ####    ", "   ###o##   ", "  ###o####  ", "  #k##o#k#  ", "  ########  ",
                    "   ######   ", "    ####    ", "    ####    ", "   ######   ", "  oooooooo  ", " ########## "},
            {" ## #### ## ", " ## #### ## ", " ########## ", "  oooooooo  ", "  ########  ", "  #kk##kk#  ",
                    "  ########  ", "  ###oo###  ", "  ########  ", " ########## ", " oooooooooo ", "############"},
            {" #  #  #  # ", " ## #  # ## ", " ########## ", "  ########  ", "  #k####k#  ", "  ########  ",
                    "   #oooo#   ", "    ####    ", "   ######   ", "  ########  ", " oooooooooo ", "############"},
            {"     ##     ", "   ######   ", "     ##     ", "  ## ## ##  ", " ########## ", " ##k####k## ",
                    "  ########  ", "   oooooo   ", "   ######   ", "  ########  ", " oooooooooo ", "############"},
            {"  ##    ##  ", " ####  #### ", "############", "#oooooooooo#", "#ok####k##o#", "#o##k##k##o#",
                    "#ok##k####o#", "#o##o##o##o#", "#oooooooooo#", "#####oo#####", "############", " ##      ## "}};

    private void piece(Canvas c, int which, float left, float upper, float size, int colour) {
        String[] art = PIECES[which];
        int dark = 0xFF000000 | (colour & 0xFEFEFE) >> 1;
        if (size >= 4) {
            float edge = size * 0.45f;
            for (int row = 0; row < art.length; row++) {
                for (int column = 0; column < art[row].length(); column++) {
                    if (art[row].charAt(column) == ' ') continue;
                    fill(c, left + column * size - edge, upper + row * size - edge,
                            left + (column + 1) * size + edge, upper + (row + 1) * size + edge, 0xFF0A0812);
                }
            }
        }
        for (int row = 0; row < art.length; row++) {
            for (int column = 0; column < art[row].length(); column++) {
                char tone = art[row].charAt(column);
                if (tone == ' ') continue;
                fill(c, left + column * size, upper + row * size, left + (column + 1) * size,
                        upper + (row + 1) * size, tone == 'k' ? 0xFF15131F : tone == 'o' ? dark : colour);
                if (size >= 4 && tone == '#') {
                    boolean lit = column == 0 || art[row].charAt(column - 1) == ' ';
                    boolean shaded = column + 1 >= art[row].length() || art[row].charAt(column + 1) == ' ';
                    if (lit || shaded) {
                        fill(c, left + column * size, upper + row * size, left + (column + 0.5f) * size,
                                upper + (row + 1) * size, lit ? 0x77FFFFFF : 0x55000000);
                    }
                }
            }
        }
    }

    private void world(Canvas c) {
        write(c, GameStory.NAMES[room], 180, top + 6, 18, WHITE, Paint.Align.CENTER);
        float upper = top + 20;
        for (int row = 0; row <= 10; row++) {
            for (int column = 0; column <= 10; column++) {
                float left = 4 + column * 32, above = upper + row * 32;
                char tile = at(column, row);
                // the maze is dark: only what is near can be seen
                if (room == 8 && Math.abs(column - x) + Math.abs(row - y) > 3) continue;
                if (tile == '#' || tile == 'c') {
                    wall(c, left, above, column, row);
                    if (tile == 'c') {
                        fill(c, left + 14, above + 3, left + 17, above + 18, 0xFF000000);
                        fill(c, left + 17, above + 16, left + 20, above + 29, 0xFF000000);
                    }
                    continue;
                }
                fill(c, left, above, left + 32, above + 32, (row + column) % 2 == 0 ? 0xFF2A2440 : 0xFF100E1A);
                ground(c, left, above, column, row);
                if (row == 5 && room != 8) {
                    fill(c, left, above + 4, left + 32, above + 28, 0x55A02848);
                    fill(c, left, above + 4, left + 32, above + 6, 0x88FFD84A);
                    fill(c, left, above + 26, left + 32, above + 28, 0x88FFD84A);
                }
                if (tile == 'S') {
                    fill(c, left + 5, above + 18, left + 27, above + 26, GREY);
                    fill(c, left + 8, above + 16, left + 24, above + 20, WHITE);
                    write(c, "*", left + 16, above + 16, 22, YELLOW, Paint.Align.CENTER);
                } else if (tile == 'N') {
                    if (room == 10) sprite(c, OWL, left, above, 4);
                    else sprite(c, OLD, left, above + (int) (time * 2) % 2 * 2, 4);
                } else if (tile == 'p') {
                    fill(c, left + 9, above + 6, left + 23, above + 26, WHITE);
                    for (int line = 10; line < 24; line += 4) fill(c, left + 12, above + line, left + 20, above + line + 2, GREY);
                } else if (tile >= '1' && tile <= '4') {
                    int tone = (solved & 1 << room) != 0 || "1324".indexOf(tile) < step ? YELLOW : GREY;
                    fill(c, left + 7, above + 7, left + 12, above + 26, tone);
                    fill(c, left + 20, above + 7, left + 25, above + 26, tone);
                    fill(c, left + 7, above + 7, left + 25, above + 12, tone);
                } else if (tile >= 'h' && tile <= 'j') {
                    fill(c, left + 14, above + 3, left + 18, above + 9, GREY);
                    fill(c, left + 9, above + 9, left + 23, above + 22, AMBER);
                    fill(c, left + 6, above + 20, left + 26, above + 25, AMBER);
                    fill(c, left + 14, above + 26, left + 18, above + 30, GREY);
                } else if (tile >= 'x' && tile <= 'z') {
                    box(c, left + 4, above + 4, left + 28, above + 28, AMBER);
                    write(c, tile == 'x' ? "А" : tile == 'y' ? "Б" : "В", left + 16, above + 23, 18, AMBER,
                            Paint.Align.CENTER);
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
                } else if (tile == 'E' && room < LAST) {
                    int guard = GameStory.GUARD[room];
                    paint.setColor(0x33000000 | TINT[guard] & 0xFFFFFF);
                    c.drawCircle(left + 16, above + 16, 19 + (float) Math.sin(time * 4) * 3, paint);
                    piece(c, guard, left + 4, above + 4 + (float) Math.sin(time * 3) * 2, 2, TINT[guard]);
                } else if (tile == 'E' && boss != null) {
                    // a picture takes the brush's transparency, and the floor leaves it faint
                    paint.setColor(0xFFFFFFFF);
                    c.drawBitmap(boss, null, new RectF(left - 8, above - 12, left + 40, above + 36), paint);
                }
            }
        }
        if (room != 8) {
            props(c, upper);
            trim(c, upper);
        }
        paint.setColor(0x55000000);
        c.drawOval(new RectF(8 + x * 32, upper + y * 32 + 26, 32 + x * 32, upper + y * 32 + 33), paint);
        sprite(c, MOUSE, 4 + x * 32, upper + y * 32 - (held >= 0 ? (int) (time * 10) % 2 * 3 : 0), 4);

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

    /** Every hall is built of its own stone. */
    private static final int[] STONE = {0xFF5A4378, 0xFF3F6B57, 0xFF7A4B36, 0xFF77603A, 0xFF4F5F7D, 0xFF3D5C8A,
            0xFF6A5A48, 0xFF5E6068, 0xFF33304A, 0xFF83406E, 0xFF456A70, 0xFF8A6A24, 0xFF5B2E86};

    /** The same number for the same tile every time, so cracks stay where they are. */
    private int chance(int column, int row) {
        int n = (column * 374761 + row * 668265 + room * 1442695) ^ 0x5bd1e995;
        n = (n ^ n >>> 13) * 1274126177;
        return (n ^ n >>> 16) >>> 1;
    }

    private static int shade(int colour, float by) {
        int r = Math.min(255, (int) ((colour >> 16 & 255) * by)), g = Math.min(255, (int) ((colour >> 8 & 255) * by)),
                b = Math.min(255, (int) ((colour & 255) * by));
        return 0xFF000000 | r << 16 | g << 8 | b;
    }

    /** Three courses of brick with lit tops, mortar between, here and there a crack or moss. */
    private void wall(Canvas c, float left, float above, int column, int row) {
        int stone = STONE[room];
        fill(c, left, above, left + 32, above + 32, shade(stone, 0.45f));
        for (int course = 0; course < 3; course++) {
            float top2 = above + course * 11;
            int shift = (course + row) % 2 == 0 ? 0 : 8;
            for (float from = -16 + shift; from < 32; from += 16) {
                float l = Math.max(0, from), r = Math.min(32, from + 15);
                if (r <= l) continue;
                float tone = 0.78f + chance(column * 7 + (int) from, row * 5 + course) % 30 / 100f;
                fill(c, left + l, top2, left + r, Math.min(above + 32, top2 + 10), shade(stone, tone));
                fill(c, left + l, top2, left + r, top2 + 2, shade(stone, tone * 1.3f));
                fill(c, left + l, Math.min(above + 30, top2 + 8), left + r, Math.min(above + 32, top2 + 10),
                        shade(stone, tone * 0.7f));
            }
        }
        int luck = chance(column, row) % 12;
        if (luck == 0) {
            fill(c, left + 9, above + 6, left + 11, above + 15, 0xFF140F1F);
            fill(c, left + 11, above + 13, left + 16, above + 15, 0xFF140F1F);
            fill(c, left + 15, above + 15, left + 17, above + 22, 0xFF140F1F);
        } else if (luck == 1) {
            for (int i = 0; i < 9; i++) {
                int spot = chance(column + i, row - i);
                fill(c, left + spot % 26, above + 22 + spot / 31 % 8, left + spot % 26 + 4, above + 25 + spot / 31 % 8,
                        0xBB4E8A52);
            }
        }
    }

    /** Grit, cracks, and the shadow a wall throws on the floor under it. */
    private void ground(Canvas c, float left, float above, int column, int row) {
        for (int i = 0; i < 4; i++) {
            int spot = chance(column * 13 + i, row * 17 - i);
            fill(c, left + spot % 30, above + spot / 37 % 30, left + spot % 30 + 2, above + spot / 37 % 30 + 2,
                    i % 2 == 0 ? 0x22FFFFFF : 0x55000000);
        }
        fill(c, left, above, left + 32, above + 1, 0x18FFFFFF);
        fill(c, left, above, left + 1, above + 32, 0x18FFFFFF);
        if (chance(column, row) % 17 == 0) {
            fill(c, left + 6, above + 20, left + 13, above + 21, 0x66000000);
            fill(c, left + 12, above + 21, left + 18, above + 22, 0x66000000);
            fill(c, left + 17, above + 22, left + 19, above + 27, 0x66000000);
        }
        if (at(column, row - 1) == '#') {
            fill(c, left, above, left + 32, above + 6, 0x77000000);
            fill(c, left, above + 6, left + 32, above + 11, 0x33000000);
        }
    }

    /** What makes a hall its own: things on the far wall and marks on the floor. */
    private void props(Canvas c, float upper) {
        float sway = (float) Math.sin(time * 1.6f) * 2;
        for (int column = 1; column <= 9; column++) {
            float left = 4 + column * 32, above = upper;
            if (at(column, 0) != '#') continue;
            if (room == 2 && column != 2 && column != 8) {
                fill(c, left + 2, above + 4, left + 30, above + 30, 0xFF2A1A12);
                for (int book = 0; book < 6; book++) {
                    int spot = chance(column, book);
                    fill(c, left + 4 + book * 4, above + 8 + spot % 7, left + 7 + book * 4, above + 28,
                            new int[] {0xFFB0413E, 0xFF3E7CB0, 0xFFB08D3E, 0xFF5A9E63}[spot % 4]);
                }
            } else if ((room == 7 || room == 9 || room == 11 || room == 12) && column % 2 == 1) {
                int cloth = room == 7 ? 0xFF8A8F9C : room == 9 ? 0xFFC0398B : room == 11 ? 0xFFC79A1E : 0xFF7B3FC4;
                fill(c, left + 7, above + 3, left + 25, above + 6, 0xFFFFD84A);
                fill(c, left + 9, above + 6, left + 23 + sway / 2, above + 34, cloth);
                fill(c, left + 9 + sway, above + 34, left + 14 + sway, above + 40, cloth);
                fill(c, left + 18 + sway, above + 34, left + 23 + sway, above + 40, cloth);
                piece(c, room == 7 ? ROOK : room == 9 ? 4 : room == 11 ? 5 : 0, left + 10, above + 12, 1, WHITE);
            } else if (room == 3 || room == 4) {
                fill(c, left + 10, above + 8, left + 13, above + 22, 0xFF9AA0AC);
                fill(c, left + 19, above + 8, left + 22, above + 22, 0xFF9AA0AC);
                fill(c, left + 10, above + 8, left + 22, above + 11, 0xFF9AA0AC);
            } else if (room == 6 && column % 2 == 0) {
                fill(c, left + 15 + sway, above, left + 17 + sway, above + 34, 0xFFC9A36A);
                fill(c, left + 13 + sway, above + 34, left + 19 + sway, above + 42, 0xFFC9A36A);
            } else if ((room == 1 || room == 5) && column % 3 == 0) {
                piece(c, room == 1 ? 0 : 2, left + 4, above + 4, 2, 0xFF8C86A8);
            }
        }
        if (room == 10) {
            for (int i = 0; i < 22; i++) {
                float glow = (float) Math.abs(Math.sin(time * 2 + i));
                fill(c, 40 + chance(i, 1) % 280, upper + 36 + chance(i, 2) % 270, 43 + chance(i, 1) % 280,
                        upper + 39 + chance(i, 2) % 270, (int) (40 + 120 * glow) << 24 | 0x9FE8FF);
            }
        }
        if (room == 0 || room == 12) {
            for (int i = 0; i < 7; i++) {
                float px = 52 + i * 38, py = upper + (room == 0 ? 262 : 250) + (i % 2) * 12;
                paw(c, px, py, 5, room == 0 ? 0x44FFFFFF : 0x66FF9DC8);
            }
        }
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
        float shift = shake > 0 ? (random.nextFloat() - 0.5f) * 10 : 0;
        floor(c);
        arena(c);
        if (foe == CAT && boss != null) {
            paint.setFilterBitmap(false);
            paint.setColor(0xFFFFFFFF);
            c.drawBitmap(boss, null, new RectF(100 + shift, top + 4, 260 + shift, top + 164), paint);
        } else {
            float bob = (float) Math.sin(time * 3) * 4;
            paint.setColor(0x66000000);
            c.drawOval(new RectF(125, top + 148, 235, top + 164), paint);
            piece(c, SHAPE[foe], 120 + shift, top + 24 + bob, 10, TINT[foe]);
        }
        write(c, FOES[foe], 180, top + 192, 17, kind() ? YELLOW : WHITE, Paint.Align.CENTER);
        fill(c, 90, top + 202, 270, top + 210, 0xFF5A1826);
        fill(c, 90, top + 202, 90 + 180f * Math.max(0, foeHp) / HP[foe], top + 210, GREEN);

        if (mode == DODGE) {
            box(c, bx0, by0, bx1, by1, boss() && foeHp < HP[foe] / 2 ? RED : WHITE);
            for (Shot s : shots) {
                if (s.look == 8) {
                    int tone = s.tone == 0 ? 0xFFFFFFFF : s.tone == 1 ? 0xFF35A7FF : 0xFFFF9D2E;
                    float l = Math.max(bx0, s.x), r = Math.min(bx1, s.x + s.w), t = Math.max(by0, s.y),
                            b = Math.min(by1, s.y + s.h);
                    if (r <= l || b <= t) continue;
                    fill(c, l, t, r, b, 0x66000000 | tone & 0xFFFFFF);
                    c.save();
                    c.clipRect(l, t, r, b);
                    if (s.w >= s.h) {
                        for (float at = s.x; at < s.x + s.w; at += 13) piece(c, PAWN, at, s.y + 1, 1, tone);
                    } else {
                        for (float at = s.y; at < s.y + s.h; at += 13) piece(c, PAWN, s.x + 3, at, 1, tone);
                    }
                    c.restore();
                } else if (s.look == 9) {
                    float cos = (float) Math.cos(s.angle), sin = (float) Math.sin(s.angle);
                    c.save();
                    c.clipRect(bx0 - 24, by0 - 24, bx1 + 24, by1 + 24);
                    paint.setStrokeCap(Paint.Cap.BUTT);
                    if (s.warn > 0) {
                        paint.setStrokeWidth(2);
                        paint.setColor((int) (time * 14) % 2 == 0 ? 0xCCFF4D6A : 0x66FF4D6A);
                        c.drawLine(s.x, s.y, s.x + cos * 420, s.y + sin * 420, paint);
                    } else {
                        float swell = Math.max(0.2f, Math.min(1, s.life / s.fire * 1.6f));
                        paint.setStrokeWidth(30 * swell);
                        paint.setColor(0xAAB05CFF);
                        c.drawLine(s.x, s.y, s.x + cos * 420, s.y + sin * 420, paint);
                        paint.setStrokeWidth(14 * swell);
                        paint.setColor(WHITE);
                        c.drawLine(s.x, s.y, s.x + cos * 420, s.y + sin * 420, paint);
                    }
                    if (boss != null) {
                        c.drawBitmap(boss, null, new RectF(s.x - 17, s.y - 17, s.x + 17, s.y + 17), paint);
                        paint.setColor(s.warn > 0 ? 0xFFFF4D6A : WHITE);
                        float glow = s.warn > 0 ? 1.5f + Math.max(0, 1 - s.warn) * 2 : 4;
                        c.drawCircle(s.x - 6, s.y + 1, glow, paint);
                        c.drawCircle(s.x + 6, s.y + 1, glow, paint);
                    }
                    c.restore();
                } else if (s.look == 6) {
                    if (s.warn > 0) {
                        paint.setStyle(Paint.Style.STROKE);
                        paint.setStrokeWidth(2);
                        paint.setColor(WHITE);
                        c.drawRect(s.x + 2, s.y + 2, s.x + s.w - 2, s.y + s.h - 2, paint);
                        paint.setStyle(Paint.Style.FILL);
                    } else {
                        fill(c, s.x + 2, s.y + 2, s.x + s.w - 2, s.y + s.h - 2, 0xFFFF4D6A);
                        if (s.w == s.h) piece(c, KNIGHT, s.x + 4, s.y + 4, 3, WHITE);
                    }
                } else if (s.look == 7) {
                    float pulse = 1 + (float) Math.sin(time * 12) * 0.15f;
                    paint.setColor(0x55FFD84A);
                    c.drawCircle(s.x, s.y, 14 * pulse, paint);
                    fill(c, s.x - 8, s.y, s.x + 8, s.y + 6, YELLOW);
                    for (int tooth = -1; tooth <= 1; tooth++) {
                        fill(c, s.x + tooth * 6 - 2, s.y - 7, s.x + tooth * 6 + 2, s.y, YELLOW);
                    }
                } else {
                    float size = s.look == PAWN || s.r < 7 ? 1.3f : 1.7f;
                    paint.setColor(0x40FFFFFF);
                    c.drawCircle(s.x - s.vx * 0.05f, s.y - s.vy * 0.05f, s.r * 0.8f, paint);
                    c.drawCircle(s.x - s.vx * 0.1f, s.y - s.vy * 0.1f, s.r * 0.5f, paint);
                    piece(c, s.look, s.x - 6 * size, s.y - 6 * size, size, foe == CAT ? WHITE : TINT[foe]);
                }
            }
            if (hurt <= 0 || (int) (hurt * 12) % 2 == 0) {
                paint.setColor(foe == CAT ? 0x33FF4D6A : 0x334FE3FF);
                c.drawCircle(soulX, soulY, 13 + (float) Math.sin(time * 8) * 2, paint);
                paw(c, soulX, soulY, 8, foe == CAT ? RED : CYAN);
            }
        } else {
            box(c, 14, 270, 346, 460, WHITE);
            if (mode == AIM) {
                for (int i = 0; i < 9; i++) {
                    fill(c, 30 + i * 37, 320, 32 + i * 37, 410, i == 4 ? YELLOW : 0xFF2E2A44);
                }
                fill(c, 30 + aim * 300 - 5, 305, 30 + aim * 300 + 5, 425, WHITE);
                write(c, "Удар " + (hits + 1) + " из 3: жми в центре", 180, 446, 13, GREY, Paint.Align.CENTER);
            } else if (mode == TALK && !lines.isEmpty()) {
                write(c, shown(), 28, 305, 15, WHITE, Paint.Align.LEFT);
            } else if (list < 0) {
                write(c, "* " + named(foe) + " ждёт." + (kind() ? "\n* Его можно пощадить." : ""), 28, 305, 15, WHITE,
                        Paint.Align.LEFT);
            } else {
                String[] choices = choices();
                for (int i = 0; i < choices.length; i++) {
                    write(c, "* " + choices[i], 40, 310 + i * 40, 18,
                            list == 3 && i == 0 && kind() ? YELLOW : WHITE, Paint.Align.LEFT);
                }
            }
        }
        String who = (nick().isEmpty() ? "МЫШОНОК" : nick().toUpperCase()) + "  УР " + level();
        paint.setTextSize(14);
        float fits = Math.min(14, 14 * 148 / paint.measureText(who));
        write(c, who, 16, 494, fits, WHITE, Paint.Align.LEFT);
        fill(c, 170, 482, 280, 496, 0xFF5A1826);
        fill(c, 170, 482, 170 + 110f * Math.max(0, hp) / most(), 496, YELLOW);
        write(c, Math.max(0, hp) + "/" + most(), 346, 494, 13, WHITE, Paint.Align.RIGHT);
        String[] buttons = {"УДАР", "ДЕЙСТВИЕ", "ПРЕДМЕТ", "МИЛОСТЬ"};
        for (int i = 0; i < 4; i++) {
            int colour = mode == MENU && list == i ? YELLOW : AMBER;
            box(c, 8 + i * 87, 510, 90 + i * 87, 556, colour);
            write(c, buttons[i], 49 + i * 87, 538, 13, colour, Paint.Align.CENTER);
        }
    }

    private String[] choices() {
        if (list == 1) {
            String[] shown = ACTS[foe].clone();
            for (int i = 0; i < shown.length; i++) shown[i] = shown[i].replace("+", "");
            return shown;
        }
        if (list == 2) return new String[] {"Молочко x" + milk, fish > 0 ? "Рыбка x1" : "—"};
        return new String[] {"Пощадить", "Убежать"};
    }

    /** A chess floor running away into the dark behind whoever stands there, and dust in the air. */
    private void floor(Canvas c) {
        float horizon = top + 100, near = 264;
        int tint = foe == CAT ? 0xB05CFF : TINT[foe] & 0xFFFFFF;
        float run = time * 0.8f % 2;
        for (int row = 0; row < 7; row++) {
            float a = (row + run % 1) / 7f, b = (row + 1 + run % 1) / 7f;
            float ya = horizon + (near - horizon) * a * a, yb = Math.min(near, horizon + (near - horizon) * b * b);
            float wide = 14 + 46 * a;
            for (int column = -7; column <= 7; column++) {
                if (((column + row + (int) run) & 1) != 0) continue;
                float left = 180 + column * wide - wide / 2;
                if (left > 360 || left + wide < 0) continue;
                fill(c, Math.max(0, left), ya, Math.min(360, left + wide), yb, (int) (20 + 60 * a) << 24 | tint);
            }
        }
        for (int i = 0; i < 24; i++) {
            float x = (i * 67 + time * (6 + i % 5)) % 360, y = top + (i * 41 + (float) Math.sin(time + i) * 9) % 230;
            fill(c, x, y, x + 2, y + 2, 0x55FFFFFF & (0x55000000 | tint));
        }
    }

    /** Torches, a carpet, cobwebs and drifting dust over the hall. */
    private void trim(Canvas c, float upper) {
        for (int column : new int[] {2, 8}) {
            float cx = 20 + column * 32, cy = upper + 14;
            float flick = (float) Math.sin(time * 13 + column) * 2;
            paint.setColor(0x22FF9D2E);
            c.drawCircle(cx, cy, 34 + flick * 2, paint);
            c.drawCircle(cx, cy, 18 + flick, paint);
            fill(c, cx - 2, cy + 2, cx + 2, cy + 14, 0xFF7A5230);
            fill(c, cx - 4, cy - 6 - flick, cx + 4, cy + 3, AMBER);
            fill(c, cx - 2, cy - 3 - flick, cx + 2, cy + 3, YELLOW);
        }
        paint.setStrokeWidth(1);
        paint.setColor(0x55FFFFFF);
        for (int i = 1; i <= 3; i++) {
            c.drawLine(36, upper + 32 + i * 9, 36 + i * 9, upper + 32, paint);
            c.drawLine(36, upper + 32, 36 + 30 - i * 3, upper + 32 + i * 9, paint);
        }
        for (int i = 0; i < 18; i++) {
            float x = 40 + (i * 53 + time * (4 + i % 4)) % 280;
            float y = upper + 40 + (i * 37 + (float) Math.sin(time * 0.7f + i) * 12 + 300) % 280;
            fill(c, x, y, x + 2, y + 2, 0x40FFF0C0);
        }
    }

    /** Pillars with candles, and for a boss an aura and its own things drifting behind. */
    private void arena(Canvas c) {
        int tint = (foe == CAT ? 0xB05CFF : TINT[foe]) & 0xFFFFFF;
        if (boss()) {
            for (int ring = 0; ring < 3; ring++) {
                float grow = (time * 0.5f + ring / 3f) % 1;
                paint.setStyle(Paint.Style.STROKE);
                paint.setStrokeWidth(3);
                paint.setColor((int) (110 * (1 - grow)) << 24 | tint);
                c.drawCircle(180, top + 84, 50 + 110 * grow, paint);
                paint.setStyle(Paint.Style.FILL);
            }
            for (int i = 0; i < 8; i++) {
                float px = i < 4 ? 46 + i * 14 : 262 + (i - 4) * 14;
                float py = top + (i * 47 + time * (14 + i % 3 * 7)) % 170;
                if (foe == CAT) paw(c, px, py, 5, 0x55FF9DC8);
                else piece(c, SHAPE[foe], px, py, 1, 0x66000000 | tint);
            }
        }
        for (int side = 0; side < 2; side++) {
            float left = side == 0 ? 6 : 332;
            fill(c, left - 2, top + 26, left + 24, top + 36, 0xFF8A84A8);
            fill(c, left, top + 36, left + 22, top + 170, 0xFF4A4466);
            fill(c, left + 3, top + 36, left + 7, top + 170, 0xFF6E6894);
            fill(c, left + 17, top + 36, left + 19, top + 170, 0xFF2E2944);
            fill(c, left - 3, top + 170, left + 25, top + 180, 0xFF8A84A8);
            float flick = (float) Math.sin(time * 11 + side * 2) * 2;
            paint.setColor(0x28000000 | tint);
            c.drawCircle(left + 11, top + 18, 22 + flick * 2, paint);
            fill(c, left + 7, top + 16 - flick, left + 15, top + 26, 0xFF000000 | tint);
            fill(c, left + 9, top + 20 - flick, left + 13, top + 26, YELLOW);
        }
    }

    /** What flies over everything: sparks, numbers, the flash and a boss's name card. */
    private void overlay(Canvas c) {
        for (Bit b : bits) {
            if (b.text != null) write(c, b.text, b.x, b.y, 20, b.colour, Paint.Align.CENTER);
            else fill(c, b.x, b.y, b.x + b.size, b.y + b.size, b.colour);
        }
        if (flash > 0) fill(c, 0, 0, 360, height, (int) (Math.min(0.5f, flash) * 200) << 24 | 0xFFFFFF);
        if (card > 0 && foe >= 0) {
            float slide = Math.max(0, card - 1.4f) * 900;
            fill(c, 0, top + 196, 360, top + 262, 0xEE1A0A18);
            fill(c, 0, top + 196, 360, top + 199, RED);
            fill(c, 0, top + 259, 360, top + 262, RED);
            write(c, foe == CAT ? "ФИНАЛЬНЫЙ БОСС" : "БОСС", 180 - slide, top + 224, 22, RED, Paint.Align.CENTER);
            write(c, named(foe), 180 + slide, top + 250, 18, WHITE, Paint.Align.CENTER);
        }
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
            screen(c, "ШАХ И МАТ", "Mittens побеждена.\nЗабери значок «Шах и мат»\nдля своего канала.",
                    "ЗАБРАТЬ БЕЙДЖ", "ИГРАТЬ ЗАНОВО");
            box(c, 60, top + 463, 300, top + 528, CYAN);
            write(c, "ПОВТОРИТЬ ЭДИТ", 180, top + 503, 17, CYAN, Paint.Align.CENTER);
        } else if (mode == DEAD) {
            screen(c, "КОНЕЦ?", voiced("Не сдавайся, мышонок.\nБлюдце молока тебя ждёт."), "ЕЩЁ РАЗ", "ВЫЙТИ");
        } else if (mode == CHESS) {
            float jolt = shake > 0 ? (random.nextFloat() - 0.5f) * 6 : 0;
            c.save();
            c.translate(jolt, 0);
            drawBoard(c);
            c.restore();
        } else if (mode == WORLD) {
            world(c);
        } else if (foe >= 0) {
            fight(c);
        }
        overlay(c);
        if (TEST_JUMP && (mode == WORLD || mode == WON || mode == DEAD)) {
            box(c, 258, top - 32, 356, top - 8, RED);
            write(c, "К MITTENS", 307, top - 15, 12, RED, Paint.Align.CENTER);
        }
        c.restore();
        if (!editing) music.play(mode == WORLD || mode == WON || mode == DEAD ? GameMusic.WALK
                : boss() ? GameMusic.BOSS : GameMusic.FIGHT);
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
        if (editing) return true;
        if (TEST_JUMP && (mode == WORLD || mode == WON || mode == DEAD) && tx > 250 && ty < top - 4) {
            if (action == MotionEvent.ACTION_DOWN) jump();
            return true;
        }
        if (mode == DODGE) {
            // the soul moves as the finger does, so the finger need not cover it
            if (action == MotionEvent.ACTION_MOVE) {
                if (Math.hypot(tx - lastX, ty - lastY) > 0.6f) movedAt = time;
                soulX = Math.max(bx0 + 9, Math.min(bx1 - 9, soulX + (tx - lastX) * 1.3f));
                soulY = Math.max(by0 + 9, Math.min(by1 - 9, soulY + (ty - lastY) * 1.3f));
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
        if (card > 0.4f) return true;
        if (mode == CHESS) {
            touchBoard(tx, ty);
        } else if (mode == AIM) {
            strike(aim);
        } else if (mode == TALK) {
            next();
        } else if (mode == MENU) {
            menu(tx, ty);
        } else if (mode == WON && ty > top + 463 && ty < top + 528) {
            reel(() -> {
            });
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
                hits = 0;
                sum = 0;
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
        name.setText(prefs.getString("saga_handle", ""));
        new Sheet(getContext())
                .setTitle("Значок «Шах и мат»")
                .setView(name)
                .setPositiveButton("Получить", (d, w) -> send(name.getText().toString().trim()))
                .setNegativeButton("Отмена", null)
                .show();
    }

    private boolean editing;

    private void reel(Runnable after) {
        editing = true;
        music.stop();
        GameEdit.play(getContext(), prefs.getString("saga_handle", ""), () -> {
            editing = false;
            after.run();
        });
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

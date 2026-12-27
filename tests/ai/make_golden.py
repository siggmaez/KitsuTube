"""Writes golden.json from kitsuAI's Python, which the mod's Java must agree with.

    python tests/ai/make_golden.py <kitsuAI checkout>
"""
import json, pathlib, sys

sys.path.insert(0, sys.argv[1])
from kitsuai import apply as ap, protocol
from kitsuai.retrieval import Index
from kitsuai.schema import load

S = load(pathlib.Path(__file__).resolve().parents[2] / "assistant" / "settings.json")
index = Index(S)
dump = protocol.dumps

phrases = ["вырубай шортсы и включи снег", "вырубай рекламу", "убери шортсы", "сделай потемнее", "enable snow",
           "включи жидкое стекло", "снег быстрее 200", "Ещё крутить аватарки, аватарки треугольник", "размытие",
           "хочу акцент розовый и тема тёмная", "отключи обход", "включи byedpi", "регион германия", "скрой лайки",
           "открой камеру", "какая погода", "", "!!!", "shorts off please", "фоновый режим включи пж",
           "убери стримы, посты и просмотры", "шрифт моноширинный", "волна повыше", "анимации", "амбиент на 60 кадров",
           "😀 кот " * 60]
for s in S.values():
    phrases += [s["title_ru"], "включи " + s["synonyms"][0], s["synonyms"][-1] + " выключи пж"]

state = {"theme": "dark", "snow": True, "snow_speed": 150, "route": "off"}
searches = []
for text in dict.fromkeys(phrases):
    cut = text[:300]
    found = index.search(cut)
    searches.append({"phrase": text, "found": found, "prompt": protocol.user_prompt(S, cut, found, state),
                     "schema": dump(protocol.json_schema(S, found))})

offered = ["snow", "snow_speed", "theme", "route"]
answers = []
for text in ['{"changes":[{"key":"snow","value":true}]}', '{"changes":[{"key":"theme","value":"light"}]}',
             '{"changes":[{"key":"snow_speed","value":250}]}', '{"changes":[{"key":"snow_speed","value":251}]}',
             '{"changes":[{"key":"snow_speed","value":100.0}]}', '{"changes":[{"key":"snow_speed","value":true}]}',
             '{"changes":[{"key":"snow","value":1}]}', '{"changes":[{"key":"theme","value":"pink"}]}',
             '{"changes":[{"key":"pin","value":0}]}', '{"changes":[{"key":"cat","value":true}]}', '{"changes":[]}',
             '{"changes":[{"key":"snow","value":true},{"key":"snow","value":false}]}',
             '{"changes":[{"key":"snow"}]}', '{"changes":[{"key":"snow","value":true,"x":1}]}',
             '{"changes":[{"key":"snow","value":true}],"none":true}', '{"none":true}', '{"none":false}',
             '{"clarify":"Какую тему?"}', '{"clarify":""}', '{"clarify":"' + "а" * 121 + '"}',
             '{"clarify":"' + "а" * 120 + '"}', '{}', '[]', 'привет', '{"none":true} x',
             ' { "changes" : [ { "key" : "snow" , "value" : false } ] } ', '{"clarify":"\\u0414\\u0430\\n?"}']:
    try:
        protocol.validate(S, text, offered)
        ok = True
    except (ValueError, TypeError):
        ok = False
    answers.append({"text": text, "ok": ok})

plans = []
for before, changes in [({}, [("snow_speed", 200), ("route", "off")]), ({"snow": True}, [("snow", True)]),
                        ({}, [("wave_length", "dense")]), ({"wave": False}, [("wave_high", "high")]),
                        ({}, [("snow", False), ("snow_amount", 90)]), (state, [("theme", "light"), ("no_shorts", True)])]:
    planned = ap.plan(S, before, [{"key": k, "value": v} for k, v in changes])
    plans.append({"state": before, "changes": [{"key": k, "value": v} for k, v in changes],
                  "planned": [list(p) for p in planned]})

out = {"system": protocol.SYSTEM, "state": state, "offered": offered, "searches": searches,
       "answers": answers, "plans": plans}
pathlib.Path(__file__).with_name("golden.json").write_text(dump(out) + "\n", encoding="utf-8", newline="\n")
print(len(searches), "searches,", len(answers), "answers,", len(plans), "plans")

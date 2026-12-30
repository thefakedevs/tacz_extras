"""Bundle the exact tested JAR and raw game views. No profile data or runtime logs leave the demo."""
from pathlib import Path
from base64 import b64encode
from hashlib import sha256
from html import escape
import argparse
import re
import shutil
import zipfile


def results(folder, filename, done, prefix="PRONE PASS "):
    lines = (folder / filename).read_text(encoding="utf-8", errors="replace").splitlines()
    if not any(done in line for line in lines):
        raise SystemExit(f"Incomplete run in {folder}")
    return [line[line.index(prefix):] for line in lines if prefix in line]


parser = argparse.ArgumentParser(description=__doc__)
parser.add_argument("demo", type=Path)
parser.add_argument("server", type=Path)
parser.add_argument("--without-revive", type=Path)
parser.add_argument("--baseline", type=Path)
args = parser.parse_args()
client = results(args.demo, "test.out", "PRONE DONE")
server = results(args.server, "server.out", "PRONE DEDICATED DONE")
jar = args.demo / "mods/tacz_extras.jar"
dedicated, = (args.server / "mods").glob("tacz_extras-*.jar")
digest = sha256(jar.read_bytes()).hexdigest()
other_checks = []
tested = [dedicated]
if "mixins.superbwarfare.json:ClientLevelMixin from mod superbwarfare" in (
        args.server / "server.out").read_text(encoding="utf-8", errors="replace"):
    other_checks += ["", "При запуске выделенного сервера SBW пытался загрузить клиентский класс ClientLevel.",
                     "NeoForge отклонил загрузку ClientLevelMixin. Сервер продолжил работу и завершил тесты."]
if args.without_revive:
    other, = (args.without_revive / "mods").glob("tacz_extras-*.jar")
    tested.append(other)
    if any("playerrevive" in file.name.lower() for file in other.parent.glob("*.jar")):
        raise SystemExit("PlayerRevive installed in the optional dependency test")
    other_checks += ["", "NeoForge Dedicated Server · без PlayerRevive",
                     *results(args.without_revive, "server.out", "PRONE DEDICATED DONE")]
if args.baseline:
    tested.append(args.baseline / "mods/tacz_extras.jar")
    original = results(args.baseline, "test.out", "EXTRAS DONE client=", "EXTRAS PASS ")
    if len(original) < 12:
        raise SystemExit("Incomplete baseline checks")
    other_checks += ["", "TaCZ Extras · основные механики", *original]
    observer = next((s for s in original if s.startswith("EXTRAS PASS SBW observer ")), None)
    if observer:
        scene = (args.demo / "test.out").read_text(encoding="utf-8", errors="replace")
        sample = re.search(r"PRONE SERVER sbw head=([^\s]+) torso=([^\s]+) zones=([^\s]+)", scene)
        remote = re.search(r"observer head=([^\s]+) torso=([^\s]+) zones=([^\s]+)", observer)
        if not sample or not remote or any(abs((float(a) - float(b) + 180) % 360 - 180) > .1
                                          for a, b in zip(sample.groups(), remote.groups())):
            raise SystemExit("Remote SBW aim does not match server turn")
        other_checks += ["", sample[0],
                         "Угол корпуса и зон на сервере совпал с углом удалённой модели в тесте SBW."]
for tested_jar in tested:
    if sha256(tested_jar.read_bytes()).hexdigest() != digest:
        raise SystemExit(f"Different build in {tested_jar}")
dependencies = []
for pattern in ("tacz-neoforge-*.jar", "superbwarfare-*.jar"):
    dependency, = (args.demo / "mods").glob(pattern)
    expected = sha256(dependency.read_bytes()).hexdigest()
    for tested_jar in tested:
        copy = tested_jar.parent / dependency.name
        if not copy.exists() or sha256(copy.read_bytes()).hexdigest() != expected:
            raise SystemExit(f"Dependency mismatch for {copy}")
    dependencies.append(f"{dependency.name}  SHA-256 {expected}")
with zipfile.ZipFile(jar) as archive:
    toml = archive.read("META-INF/neoforge.mods.toml").decode("utf-8")
    version = re.search(r'^version="([A-Za-z0-9._+-]+)"', toml, re.M)[1]
    if any(n.startswith("dev/svocraft/test/") for n in archive.namelist()):
        raise SystemExit("Test code in the release build")

names = {"armed": "АК-74М", "empty": "Без оружия", "wounded": "Ранение",
         "wounded-armed": "Ранение с АК-74М", "pistol": "Glock 17", "sbw": "АК-47 · Superb Warfare",
         "aim": "Прицел вверх", "item": "Предмет в руке"}
if all((args.demo / f"prone-{mode}-{view}.png").exists()
       for mode in ("front", "heels", "turn") for view in ("side", "top")):
    names.update(front="У стены · Головой вперёд", heels="У стены · Ногами вперёд", turn="Свободный поворот у стены")
if (args.demo / "prone-standing-side.png").exists():
    names.update({"standing": "Стоя · Без оружия", "standing-armed": "Стоя · АК-74М",
                  "standing-pistol": "Стоя · Glock 17", "standing-sbw": "Стоя · АК-47 SBW",
                  "standing-aim": "Наклон ствола · TaCZ", "standing-sbw-aim": "Наклон ствола · SBW",
                  "standing-item": "Стоя · Предмет в руке", "standing-armed-turn": "Поворот · TaCZ",
                  "standing-sbw-turn": "Поворот · SBW", "standing-turn": "Поворот · Без оружия",
                  "standing-walk": "Шаг · Без оружия", "standing-armed-walk": "Шаг · TaCZ",
                  "standing-sbw-walk": "Шаг · SBW", "standing-armed-sprint": "Бег · TaCZ",
                  "standing-ads": "Прицеливание · TaCZ",
                  "standing-stride": "Движение игрока · Без оружия",
                  "standing-armed-stride": "Движение игрока · TaCZ",
                  "standing-pistol-walk": "Шаг · Glock 17", "standing-pistol-sprint": "Бег · Glock 17",
                  "standing-pistol-ads": "Прицеливание · Glock 17", "lie-ads": "Прицеливание лёжа",
                  "crawl-armed": "Ползком · АК-74М", "crawl": "Ползком · Без оружия",
                  "crawl-pistol": "Ползком · Glock 17", "crawl-sbw": "Ползком · АК-47 SBW",
                  "lie-pistol-ads": "Прицеливание лёжа · Glock 17"})
limbs = {"head": "голова", "body": "корпус", "left arm": "левая рука", "right arm": "правая рука",
         "left leg": "левая нога", "right leg": "правая нога"}
measurements = {}
for line in (args.demo / "test.out").read_text(encoding="utf-8", errors="replace").splitlines():
    if "PRONE GAIT " not in line:
        continue
    mode, raw = line.split("PRONE GAIT ", 1)[1].split(" ", 1)
    limb, model, shape, points = raw.rsplit(" ", 3)
    measurements.setdefault(mode, {})[limb] = (int(model), int(shape), int(points))


def percent(a, b):
    return f"{100 * a / b:.1f}".replace(".", ",") + " %"


def movement_table(key):
    data = measurements.get(key)
    if not data:
        return ""
    if set(data) != set(limbs) or len({n for _, _, n in data.values()}) != 1:
        raise SystemExit(f"Incomplete motion results for {key}")
    model, shape, points = (sum(column) for column in zip(*data.values()))
    rows = "".join(f"<tr><td>{limbs[part].capitalize()}</td><td>{percent(a, n)}</td>"
                   f"<td>{percent(b, n)}</td></tr>" for part, (a, b, n) in data.items())
    return (f'<details class="motion"><summary>Замеры по частям тела · {points // 750} кадров</summary>'
            '<p>По 125 точек в каждой части тела на кадр. Первая доля показывает, как часто коллайдер '
            'покрывает модель. Вторая показывает, какая часть коллайдера остаётся внутри модели.</p>'
            '<table><thead><tr><th>Часть тела</th><th>Модель в коллайдере</th>'
            '<th>Коллайдер в модели</th></tr></thead><tbody>' + rows + '</tbody>'
            f'<tfoot><tr><td>Все части</td><td>{percent(model, points)}</td>'
            f'<td>{percent(shape, points)}</td></tr></tfoot></table></details>')


views = []
for key, label in names.items():
    images = []
    second = ("front", "Спереди") if key.startswith("standing") else ("top", "Сверху")
    for side, title in (("side", "Сбоку"), second):
        data = (args.demo / f"prone-{key}-{side}.png").read_bytes()
        uri = "data:image/png;base64," + b64encode(data).decode("ascii")
        images.append(f'<figure><img alt="{label} · {title}" width="1280" height="720" loading="lazy" src="{uri}"><figcaption>{title}</figcaption></figure>')
    views.append(f'<article id="{key}"><h2>{label}</h2><div class="views">{"".join(images)}</div>{movement_table(key)}</article>')

out = args.demo.parent / ("prone-review-" + digest[:10])
out.mkdir(exist_ok=True)
shutil.copyfile(jar, out / dedicated.name)
proof = "\n".join(["TaCZ Extras " + version, "SHA-256 " + digest, *dependencies, "",
                   "Minecraft 1.21.1 · NeoForge 21.1.268", *client, "", "NeoForge Dedicated Server", *server,
                   *other_checks]) + "\n"
(out / "checks.txt").write_text(proof, encoding="utf-8")
body = """<!doctype html><html lang="ru"><meta charset="utf-8">
<meta name="viewport" content="width=device-width, initial-scale=1">
<title>TaCZ Extras · Зоны попадания</title>
<style>
*{box-sizing:border-box}html{scroll-behavior:smooth;scroll-padding-top:80px}body{margin:0 auto;padding:32px clamp(16px,4vw,70px);
max-width:1750px;background:#101519;color:#f1f5f4;font:16px/1.5 system-ui,sans-serif}
header,footer{max-width:850px}small,figcaption{color:#adc3ca;font:600 13px/1.5 ui-monospace,monospace}
h1{font-size:clamp(30px,4vw,52px);letter-spacing:-.04em;margin:10px 0;line-height:1.13}
h2{font-size:22px;font-weight:600;margin:22px 0 12px}p{color:#bfced2}
nav{display:flex;flex-wrap:wrap;gap:8px;padding:10px 0}a{color:#d5e6e9;text-decoration:none}
nav a{border:1px solid #3c494f;border-radius:20px;padding:5px 13px;font-size:14px}
.motion{margin:8px 0 24px;color:#c5dfe6;max-width:740px}.motion summary{color:#8fdbef}
table{width:100%;border-collapse:collapse;font-size:clamp(12px,2vw,15px);font-variant-numeric:tabular-nums}
th,td{padding:7px 4px;border-bottom:1px solid #334249;text-align:right}th{font-weight:500;line-height:1.2}
th:first-child,td:first-child{text-align:left}tfoot{font-weight:600;color:#fff}
a:hover,a:focus{color:white;border-color:white}section{display:flex;gap:10px 24px;flex-wrap:wrap;background:#101519;
position:sticky;top:0;z-index:1;border-bottom:1px solid #425159;padding:14px 0;font-weight:600}
b::before{content:"";display:inline-block;width:12px;height:12px;border:2px solid currentColor;margin-right:8px;border-radius:3px}
.views{display:grid;grid-template-columns:repeat(2,minmax(0,1fr));gap:14px}figure{margin:0}
img{width:100%;height:auto;display:block;border-radius:7px}figcaption{margin-top:5px}pre{white-space:pre-wrap;overflow-wrap:anywhere;color:#b9d1da}
.up{margin-left:auto}article:target h2{color:#ffd366}nav strong{width:100%;margin-top:.6em}
footer{padding:24px 0}summary{cursor:pointer}@media(max-width:850px){.views{grid-template-columns:1fr}section{font-size:14px}}
</style>
<header id="start"><small>SvoCraft &nbsp; / &nbsp; TaCZ Extras VERSION &nbsp; / &nbsp; NeoForge 1.21.1</small>
<h1>Зоны попадания в игрока</h1>
<p>Кадры из локального теста Minecraft. Цветные линии показывают зоны попадания.
При стрельбе учитывается первая пересечённая часть тела. Оружие в эти зоны не входит.
За столкновения со стенами отвечает обычный хитбокс Minecraft. Цветные зоны не ограничивают поворот.
В игре контуры переключаются через F3+B. Под кадрами ходьбы, бега и ползания можно раскрыть замеры.
Ракурсы движения сняты в разные моменты шага.</p></header>
<nav>NAV</nav>
<section><b style="color:#ffc43d">Голова</b><b style="color:#7aff66">Корпус</b>
<b style="color:#20e5ff">Руки</b><b style="color:#ff79ec">Ноги</b><a class="up" href="#start">К списку ↑</a></section>
<main>VIEWS</main>
<footer><h2>Проверка</h2><p>Шесть цветных зон используются только для пуль TaCZ и SBW.
Голова и конечности могут визуально заходить в блоки. У лежащего с оружием SBW при повороте мышью
вид своего персонажа от третьего лица может отличаться от вида со стороны стрелка.
Результаты замеров относятся к показанным позам и скину. Для шага и поворота стенд задаёт
параметры движения и взгляда. В движении фазы анимации ног могут отличаться от расчёта на сервере.</p>
<details><summary>Результаты тестов и контрольная сумма сборки</summary><pre>PROOF</pre></details></footer></html>"""
groups = {"armed": "Лёжа", "standing": "Стоя", "standing-walk": "Движение и прицеливание",
          "lie-ads": "Стрельба лёжа и ползание"}
nav = "".join((f'<strong>{groups[key]}</strong>' if key in groups else "") +
              f'<a href="#{key}">{label}</a>' for key, label in names.items())
body = body.replace("VERSION", version).replace("NAV", nav).replace("PROOF", escape(proof)).replace("VIEWS", "".join(views))
(out / "index.html").write_text(body, encoding="utf-8")
print(out, digest)

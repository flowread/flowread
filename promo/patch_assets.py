import io

p = 'promo/render_assets.py'
s = open(p, encoding='utf-8').read()
pairs = [
    ('gd.ellipse([W / 2 - 300, 460, W / 2 + 300, 1060]', 'gd.ellipse([W / 2 - 300, 550, W / 2 + 300, 1150]'),
    ('img.alpha_composite(mark, ((W - 168) // 2, 560))', 'img.alpha_composite(mark, ((W - 168) // 2, 650))'),
    ('b[0], 800), title', 'b[0], 890), title'),
    ('b[0], 960), sub', 'b[0], 1050), sub'),
    ('d.line([(W / 2 - 110, 1070), (W / 2 + 110, 1070)]', 'd.line([(W / 2 - 110, 1160), (W / 2 + 110, 1160)]'),
    ('d.text((x, 1122), t', 'd.text((x, 1212), t'),
    ('d.text((x + gap - 4, 1118), "\u00b7"', 'd.text((x + gap - 4, 1208), "\u00b7"'),
    ('gd.ellipse([W / 2 - 340, 520, W / 2 + 340, 1120]', 'gd.ellipse([W / 2 - 340, 610, W / 2 + 340, 1210]'),
    ('img.alpha_composite(mark, ((W - 150) // 2, 610))', 'img.alpha_composite(mark, ((W - 150) // 2, 700))'),
    ('b[0], 830), t1', 'b[0], 920), t1'),
    ('b[0], 960), t2', 'b[0], 1050), t2'),
    ('b[0], 1090), t3', 'b[0], 1180), t3'),
]
for a, b in pairs:
    if a not in s:
        print('MISS:', a)
    s = s.replace(a, b)
open(p, 'w', encoding='utf-8').write(s)
print('patched')

"""Genera datos sintéticos sin recurrir a apuntes. Ejecutar con Pillow y Caveat regular."""
from pathlib import Path
import sys
from PIL import Image, ImageDraw, ImageFont

font = ImageFont.truetype(sys.argv[1], 82)
small = ImageFont.truetype(sys.argv[1], 49)
target = Path(sys.argv[2])
lines = ['Buenos días', 'Hola mundo', 'casa', 'La energía', 'Mañana', 'Notas de clase',
         'Good morning', 'Hello world', 'Study notes', 'Science', 'My homework', 'The quick fox']
evaluation = ['El árbol', 'Física', 'Una señal', 'Día de sol', 'El río', 'Música',
              'Blue sky', 'Final exam', 'Take notes', 'New page', 'White paper', 'Plan ahead']
# Conjunto de evaluación fijado antes de la primera inferencia.
formulas = ['2+3=5', '7-2=5', 'x+4=9', 'a+b=c', '3x+2=8', 'y=2x+1',
            'x^2+4', 'a^2+b^2', 'y=x^3', '1/4', 'x/2', '3/5']

for name, examples in [('lines', lines), ('evaluation', evaluation), ('basic', formulas)]:
    folder = target / name
    folder.mkdir(exist_ok=True, parents=True)
    with (folder / 'truth.tsv').open('w', encoding='utf8') as out:
        for i, value in enumerate(examples):
            im = Image.new('L', (1400, 320), 255)
            draw = ImageDraw.Draw(im)
            expected = value
            if '/' in value:
                top, bottom = value.split('/')
                draw.text((80, 68), top, font=font, anchor='mm', fill=0)
                draw.line((28, 120, 132, 120), fill=0, width=5)
                draw.text((80, 160), bottom, font=font, anchor='mm', fill=0)
                expected = r'\frac{' + top + '}{' + bottom + '}'
            elif '^' in value:
                x = 20
                sup = False
                expected = ''
                for c in value:
                    if c == '^':
                        sup = True
                        continue
                    f = small if sup else font
                    draw.text((x, 70 if sup else 110), c, font=f, anchor='ls', fill=0)
                    x += draw.textlength(c, font=f) + 3
                    expected += '^{' + c + '}' if sup else c
                    sup = False
            else:
                draw.text((20, 20), value, font=font, fill=0)
            l, u, r, b = im.point(lambda c: 255-c).getbbox()
            pad = 10 if name == 'basic' else 0
            im.crop((l-pad, u-pad, r+pad, b+pad)).save(folder / f'{i:02}.png')
            out.write(f'{i:02}.png\t{expected}\n')

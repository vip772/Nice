"""Recreate icons with Pillow and Debian fonts-dejavu-core."""
from pathlib import Path
from PIL import Image, ImageDraw, ImageFont
ROOT = Path(__file__).resolve().parents[1]
RES = ROOT / 'app/src/main/res'
FONT = '/usr/share/fonts/truetype/dejavu/DejaVuSans-Bold.ttf'
def render(size, foreground=False):
    s = size * 4
    image = Image.new('RGBA', (s, s), (0,0,0,0) if foreground else '#FF9800')
    draw = ImageDraw.Draw(image)
    font = ImageFont.truetype(FONT, int(s*(0.205 if foreground else 0.30)))
    box = draw.textbbox((0,0), 'Nice', font=font)
    draw.text(((s-box[2]+box[0])/2-box[0], (s-box[3]+box[1])/2-box[1]), 'Nice', font=font, fill='#000000')
    return image.resize((size,size),Image.Resampling.LANCZOS)
for density,size in [('mdpi',48),('hdpi',72),('xhdpi',96),('xxhdpi',144),('xxxhdpi',192)]:
    directory=RES/('mipmap-'+density); directory.mkdir(parents=True,exist_ok=True)
    for name in ['ic_launcher','ic_launcher_round']:
        image=render(size)
        if name.endswith('round'):
            mask=Image.new('L',(size*4,size*4))
            ImageDraw.Draw(mask).ellipse((0,0,size*4-1,size*4-1),fill=255)
            image.putalpha(mask.resize((size,size),Image.Resampling.LANCZOS))
        image.save(directory/(name+'.png'))
for density,size in [('mdpi',108),('hdpi',162),('xhdpi',216),('xxhdpi',324),('xxxhdpi',432)]:
    directory=RES/('drawable-'+density); directory.mkdir(parents=True,exist_ok=True)
    render(size,True).save(directory/'ic_launcher_foreground.png')
for version in ['v26','v33']:
    directory=RES/('mipmap-anydpi-'+version);directory.mkdir(parents=True,exist_ok=True)
    monochrome='\n    <monochrome android:drawable="@drawable/ic_launcher_foreground" />' if version=='v33' else ''
    xml='<adaptive-icon xmlns:android="http://schemas.android.com/apk/res/android">\n    <background android:drawable="@color/launcher_background" />\n    <foreground android:drawable="@drawable/ic_launcher_foreground" />'+monochrome+'\n</adaptive-icon>\n'
    for name in ['ic_launcher','ic_launcher_round']:
        (directory/(name+'.xml')).write_text(xml)
(ROOT/'docs/assets').mkdir(parents=True,exist_ok=True)
render(512).save(ROOT/'docs/assets/nice-icon.png')
print('Generated orange/black icons with adaptive safe-zone lettering')

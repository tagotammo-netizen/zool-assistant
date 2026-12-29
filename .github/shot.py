# One screen of the app, small, as notes on the build's page (a note holds 4096 letters, a step ten notes),
# so that how the app looks can be checked without downloading anything.
import base64, io, os, sys
from PIL import Image
name = sys.argv[1]; path = f'phone-out/zol-{name}.png'
if os.path.exists(path):
    im = Image.open(path).convert('RGB'); im.thumbnail((360, 800))
    for q in range(75, 5, -10):
        b = io.BytesIO(); im.save(b, 'WEBP', quality=q); t = base64.b64encode(b.getvalue()).decode()
        if len(t) <= 9 * 4000: break
    for k in range(0, len(t), 4000): print(f'::notice title=shot {name} {k // 4000}::{t[k:k + 4000]}')

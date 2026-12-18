"""Run with Python 3 + Pillow/RAQM, Poppler, Tesseract, and a folder with pinned models."""
import hashlib
import subprocess
import sys
import tempfile
from pathlib import Path

from PIL import Image, ImageDraw, ImageFont

mixed = "--mixed" in sys.argv[2:]

data = Path(sys.argv[1]).resolve()
hashes = {
    "ara": "e3206d3dc87fd50c24a0fb9f01838615911d25168f4e64415244b67d2bb3e729",
    "eng": "7d4322bd2a7749724879683fc3912cb542f19906c83bcc1a52132556427170b2",
}
for lang, value in hashes.items():
    assert hashlib.sha256((data / f"{lang}.traineddata").read_bytes()).hexdigest() == value

with tempfile.TemporaryDirectory() as tmp:
    p = Path(tmp) / "sample"
    image = Image.new("RGB", (1700, 1250), "white")
    draw = ImageDraw.Draw(image)
    arabic_font = ImageFont.truetype("/usr/share/fonts/truetype/noto/NotoNaskhArabic-Regular.ttf", 76)
    english_font = ImageFont.truetype("/usr/share/fonts/truetype/dejavu/DejaVuSans.ttf", 60)
    for idx, line in enumerate(("عقد الصيانة السنوي", "مدة الضمان سبعة أشهر", "تبدأ الخدمة يوم الاثنين")):
        draw.text((1500, 120 + 165 * idx), line, font=arabic_font, fill="black",
                  anchor="ra", language="ar", direction="rtl")
    draw.text((200, 750), "Service warranty: seven months.", font=english_font, fill="black")
    if mixed:
        from reportlab.lib.utils import ImageReader
        from reportlab.pdfgen.canvas import Canvas
        pdf = Canvas(str(p.with_suffix(".pdf")), pagesize=(650, 560))
        pdf.setFont("Helvetica", 14)
        pdf.drawString(36, 527, "Maintenance document")
        pdf.drawString(36, 70, "37")
        pdf.drawImage(ImageReader(image), 0, 80, 650, 420)
        pdf.save()
    else:
        image.save(p.with_suffix(".pdf"), resolution=190)
    text_layer = subprocess.check_output(["pdftotext", p.with_suffix(".pdf"), "-"]).strip()
    assert text_layer.split() == ([b"Maintenance", b"document", b"37"] if mixed else []), text_layer
    subprocess.run(["pdftoppm", "-f", "1", "-l", "1", "-scale-to", "2000", "-png", "-singlefile", p.with_suffix(".pdf"), p], check=True)
    out = subprocess.check_output(["tesseract", p.with_suffix(".png"), "stdout", "--tessdata-dir", data,
                                   "-l", "ara+eng", "--oem", "1", "--psm", "3"], text=True)
    normalized = out.translate(str.maketrans("أإآ", "ااا"))
    desired = ("مدة الضمان سبعة اشهر", "تبدا الخدمة يوم الاثنين", "Service warranty: seven months.")
    required = desired[1:] if mixed else desired
    for phrase in required:
        assert phrase in normalized, f"missing {phrase!r} from {out!r}"
    for phrase in desired:
        print(f"{'recognized' if phrase in normalized else 'missed'}: {phrase}")
    print(out)

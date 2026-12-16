
from pathlib import Path
import json
import subprocess
import tempfile

import pymupdf


ROOT = Path(__file__).resolve().parents[2]

PDF_PATH = (
    ROOT / "documents" / "approved" /
    "setif" / "Plan ORSEC Setif.pdf"
)

OUTPUT_DIR = ROOT / "data" / "ocr" / "setif"

# PDF page numbers (starting from 1)
TEST_PAGES = [14, 36, 70]

DPI = 250


def ocr_page(page, page_number):
    print(f"\nProcessing page {page_number}...")

    pix = page.get_pixmap(
        dpi=DPI,
        colorspace=pymupdf.csRGB,
        alpha=False
    )

    with tempfile.TemporaryDirectory() as temp:
        image_path = Path(temp) / "page.png"
        pix.save(str(image_path))

        result = subprocess.run(
            [
                "tesseract",
                str(image_path),
                "stdout",
                "-l", "ara+fra+eng",
                "--psm", "3"
            ],
            capture_output=True,
            text=True,
            encoding="utf-8",
            errors="replace",
            check=True
        )

        return result.stdout.strip()


def main():
    if not PDF_PATH.exists():
        raise FileNotFoundError(PDF_PATH)

    OUTPUT_DIR.mkdir(parents=True, exist_ok=True)

    with pymupdf.open(PDF_PATH) as pdf:
        print("Total pages:", len(pdf))

        for number in TEST_PAGES:
            if number < 1 or number > len(pdf):
                print("Invalid page:", number)
                continue

            page = pdf[number - 1]
            text = ocr_page(page, number)

            record = {
                "document": "Plan ORSEC Setif.pdf",
                "region": "setif",
                "page": number,
                "language": "ara+fra+eng",
                "method": "tesseract",
                "dpi": DPI,
                "review_status": "pending",
                "text": text
            }

            json_path = (
                OUTPUT_DIR / f"page_{number:03d}.json"
            )

            txt_path = (
                OUTPUT_DIR / f"page_{number:03d}.txt"
            )

            json_path.write_text(
                json.dumps(
                    record,
                    ensure_ascii=False,
                    indent=2
                ),
                encoding="utf-8"
            )

            txt_path.write_text(
                text,
                encoding="utf-8"
            )

            print("Extracted characters:", len(text))
            print("Saved:", json_path.name)

    print("\nOCR test finished.")


if __name__ == "__main__":
    main()

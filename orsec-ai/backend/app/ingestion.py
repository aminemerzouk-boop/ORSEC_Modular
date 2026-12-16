
from pathlib import Path
from collections import Counter
from zipfile import ZipFile

import pymupdf
from docx import Document


ROOT = Path(__file__).resolve().parents[2]
DOCUMENTS = ROOT / "documents" / "approved"


def analyze_pdf(path):
    print(f"\n=== PDF: {path.name} ===")

    total_text = 0
    total_images = 0
    low_text_pages = []
    ocr_candidates = []

    with pymupdf.open(path) as pdf:
        print("Pages:", len(pdf))

        for page_number, page in enumerate(pdf, start=1):
            text = page.get_text("text")
            images = page.get_images(full=True)

            text_length = len(text.strip())
            total_text += text_length
            total_images += len(images)

            if text_length < 80:
                low_text_pages.append(page_number)

                if images:
                    ocr_candidates.append(page_number)

        print("Extracted characters:", total_text)
        print("Image references:", total_images)
        print("Low-text pages:", len(low_text_pages))
        print("Possible scanned pages:", len(ocr_candidates))
        print("First low-text pages:", low_text_pages[:20])
        print("First OCR candidates:", ocr_candidates[:20])


def analyze_docx(path):
    print(f"\n=== DOCX: {path.name} ===")

    document = Document(path)

    paragraph_text = [
        p.text.strip()
        for p in document.paragraphs
        if p.text.strip()
    ]

    table_cells = [
        cell.text.strip()
        for table in document.tables
        for row in table.rows
        for cell in row.cells
        if cell.text.strip()
    ]

    with ZipFile(path) as archive:
        image_files = [
            name for name in archive.namelist()
            if name.startswith("word/media/")
            and not name.endswith("/")
        ]

        image_types = Counter(
            Path(name).suffix.lower()
            for name in image_files
        )

    print("Paragraphs:", len(document.paragraphs))
    print("Paragraphs containing text:", len(paragraph_text))
    print("Tables:", len(document.tables))
    print("Extracted characters:",
          sum(map(len, paragraph_text + table_cells)))
    print("Embedded media files:", len(image_files))
    print("Image types:", dict(image_types))

    print(
        "Note: DOCX page numbers require a rendering "
        "engine; python-docx does not provide them."
    )


def main():
    files = [
        DOCUMENTS / "tichy" / "ORSEC TICHY 2026.docx",
        DOCUMENTS / "setif" / "Plan ORSEC Setif.pdf",
    ]

    for path in files:
        if not path.exists():
            print("NOT FOUND:", path)
            continue

        try:
            if path.suffix.lower() == ".pdf":
                analyze_pdf(path)
            elif path.suffix.lower() == ".docx":
                analyze_docx(path)
        except Exception as exc:
            print(f"ERROR processing {path.name}: {exc}")


if __name__ == "__main__":
    main()

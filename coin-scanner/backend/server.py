import base64
import json
import os
from pathlib import Path

import anthropic
from fastapi import FastAPI, File, Form, HTTPException, UploadFile
from fastapi.responses import JSONResponse
from fastapi.staticfiles import StaticFiles

MODEL = "claude-sonnet-5-5"
ALLOWED_TYPES = {"image/jpeg", "image/png", "image/webp"}
MAX_BYTES = 5 * 1024 * 1024

DISCLAIMER = (
    "این نتیجه فقط بر اساس ظاهر عکس و داده‌های واردشده است و اصالت سکه را تأیید نمی‌کند. "
    "برای خرید و فروش، بررسی حضوری و گواهی معتبر لازم است."
)

PROMPT = """این تصویر(ها) سکه طلای ایرانی را نشان می‌دهد. تصویر اول روی سکه و در صورت وجود تصویر دوم پشت سکه است.
نوع انتخاب‌شده توسط کاربر: COIN_TYPE

وظیفه:
1. از روی نقش و جزئیات قابل مشاهده، نوع سکه را فقط در صورت وجود شواهد کافی برآورد کن:
   تمام بهار آزادی طرح امامی، تمام بهار آزادی طرح قدیم، نیم، ربع، گرمی یا نامشخص.
2. نشانه‌های ظاهری ضرب بانکی یا غیربانکی را بررسی کن.
3. اگر فقط یک سمت ارسال شده، محدودیت آن را صریحاً لحاظ کن.

نشانه‌هایی که باید یکی‌یکی بررسی شوند:
1. نوشته‌ها و نشان‌های قابل مشاهده، از جمله «بانک مرکزی جمهوری اسلامی ایران» یا «بانک ملی ایران»؛ نوشته را با توجه به همان سمت تصویر ارزیابی کن.
2. نقش حرم، گنبد و مناره: جزئیات تیز و واضح یا مبهم و ناهموار.
3. کیفیت کنگره‌های لبه: منظم و یکدست یا نامنظم؛ فقط اگر لبه در عکس دیده می‌شود.
4. سطح سکه: تخت و صاف یا محدب؛ فقط اگر زاویه عکس اجازه می‌دهد.
5. رنگ: فقط توصیف ظاهری رنگ؛ نور و تراز سفیدی دوربین می‌تواند رنگ را تغییر دهد.
6. سال ضرب: اگر قابل خواندن است، آن را گزارش کن؛ سال غیرمنتظره فقط هشدار است.
7. بسته‌بندی: نشانه ضعیف است و به‌تنهایی مبنای نتیجه نیست.

قوانین مهم:
- اگر کیفیت عکس برای دیدن یک نشانه کافی نیست، وضعیت آن را «نامشخص» بگذار. حدس نزن.
- اگر فقط روی سکه ارسال شده، حکم فقط می‌تواند «احتمال_بانکی»، «احتمال_غیربانکی» یا «نامشخص» باشد.
- اگر شواهد کافی نیست، حکم «نامشخص» بده.
- وزن و قطر به‌تنهایی اصالت یا بانکی بودن را ثابت نمی‌کنند.
- هیچ‌گاه اصالت سکه را تأیید نکن؛ فقط ظاهر عکس را ارزیابی کن.
- نوع سکه را از روی تصویر با احتیاط برآورد کن؛ اگر نقش برای تفکیک طرح یا قطعه کافی نیست، «نامشخص» بده.
- خروجی باید فارسی باشد.

فقط JSON برگردان، بدون متن اضافه و بدون بلاک کد، با این ساختار:
{"coin_type":"تمام امامی | تمام طرح قدیم | نیم | ربع | گرمی | نامشخص","coin_type_confidence":0.0,"features":[{"name":"نام نشانه","status":"دیده_شد | دیده_نشد | نامشخص","note":"توضیح کوتاه"}],"verdict":"بانکی | احتمال_بانکی | غیربانکی | احتمال_غیربانکی | نامشخص","confidence":0.0,"suggestions":["پیشنهاد برای عکس بهتر یا بررسی بیشتر"]}"""


app = FastAPI(title="NORA GOLD Coin Scanner API", version="2.0")


def get_anthropic_client() -> anthropic.Anthropic:
    api_key = os.getenv("ANTHROPIC_API_KEY", "").strip()
    if not api_key:
        raise HTTPException(
            status_code=503,
            detail="کلید سرویس هوش مصنوعی روی سرور تنظیم نشده است.",
        )
    return anthropic.Anthropic(api_key=api_key)


def to_image_block(data: bytes, media_type: str) -> dict:
    return {
        "type": "image",
        "source": {
            "type": "base64",
            "media_type": media_type,
            "data": base64.standard_b64encode(data).decode("utf-8"),
        },
    }


async def read_upload(file: UploadFile | None) -> dict | None:
    if file is None or not file.filename:
        return None
    if file.content_type not in ALLOWED_TYPES:
        raise HTTPException(400, "فرمت عکس باید JPG، PNG یا WEBP باشد.")
    data = await file.read(MAX_BYTES + 1)
    if not data:
        return None
    if len(data) > MAX_BYTES:
        raise HTTPException(400, "حجم هر عکس نباید بیشتر از ۵ مگابایت باشد.")
    return to_image_block(data, file.content_type)


def parse_float(value: str) -> float | None:
    try:
        normalized = (value or "").strip().replace(",", ".").replace("٫", ".")
        number = float(normalized)
        return number if number > 0 else None
    except (TypeError, ValueError):
        return None


def parse_model_json(text: str) -> dict:
    start, end = text.find("{"), text.rfind("}")
    if start == -1 or end == -1:
        raise ValueError("JSON یافت نشد")
    result = json.loads(text[start : end + 1])
    if not isinstance(result, dict):
        raise ValueError("ساختار پاسخ معتبر نیست")
    return result


def weight_check(expected: float | None, measured: float | None) -> dict | None:
    if expected is None or measured is None:
        return None
    diff_pct = abs(measured - expected) / expected * 100
    return {
        "expected": expected,
        "measured": measured,
        "diff_percent": round(diff_pct, 2),
        "warning": diff_pct > 2,
    }


@app.get("/health")
async def health():
    return {"ok": True, "service": "NORA GOLD COIN SCANNER", "version": "2.0"}


@app.post("/classify")
async def classify(
    front: UploadFile = File(...),
    back: UploadFile | None = File(None),
    coin_type: str = Form("نامشخص"),
    expected_weight: str = Form(""),
    measured_weight: str = Form(""),
):
    front_block = await read_upload(front)
    if front_block is None:
        raise HTTPException(400, "عکس روی سکه الزامی است.")

    back_block = await read_upload(back)
    images = [front_block] + ([back_block] if back_block else [])
    has_back = back_block is not None
    prompt = PROMPT.replace("COIN_TYPE", (coin_type or "نامشخص")[:80])
    content = images + [{"type": "text", "text": prompt}]

    try:
        response = get_anthropic_client().messages.create(
            model=MODEL,
            max_tokens=1400,
            messages=[{"role": "user", "content": content}],
        )
        response_text = "".join(
            block.text for block in response.content if getattr(block, "type", None) == "text"
        )
        result = parse_model_json(response_text)
    except HTTPException:
        raise
    except anthropic.APIError:
        raise HTTPException(
            502,
            "ارتباط با سرویس هوش مصنوعی ناموفق بود. تنظیمات کلید و دسترسی سرور را بررسی کنید.",
        )
    except (ValueError, json.JSONDecodeError):
        raise HTTPException(502, "پاسخ مدل قابل پردازش نبود. دوباره تلاش کنید.")

    verdict = result.get("verdict", "نامشخص")
    if not has_back:
        if verdict == "بانکی":
            verdict = "احتمال_بانکی"
        elif verdict == "غیربانکی":
            verdict = "احتمال_غیربانکی"
        if verdict != result.get("verdict"):
            result.setdefault("suggestions", []).append(
                "برای ارزیابی کامل‌تر، عکس پشت سکه را هم ارسال کنید."
            )
    if verdict not in {"بانکی", "احتمال_بانکی", "غیربانکی", "احتمال_غیربانکی", "نامشخص"}:
        verdict = "نامشخص"

    result["verdict"] = verdict
    result["coin_type"] = str(result.get("coin_type", "نامشخص"))[:80]
    try:
        result["confidence"] = min(1.0, max(0.0, float(result.get("confidence", 0))))
    except (TypeError, ValueError):
        result["confidence"] = 0.0
    try:
        result["coin_type_confidence"] = min(
            1.0, max(0.0, float(result.get("coin_type_confidence", 0)))
        )
    except (TypeError, ValueError):
        result["coin_type_confidence"] = 0.0
    if not isinstance(result.get("features"), list):
        result["features"] = []
    if not isinstance(result.get("suggestions"), list):
        result["suggestions"] = []

    weight = weight_check(parse_float(expected_weight), parse_float(measured_weight))
    if weight and weight["warning"]:
        result["suggestions"].append(
            f"وزن اندازه‌گیری‌شده {weight['measured']} گرم با وزن مرجع "
            f"{weight['expected']} گرم حدود {weight['diff_percent']}٪ اختلاف دارد. "
            "این مورد را حضوری بررسی کنید."
        )

    result["weight_check"] = weight
    result["disclaimer"] = DISCLAIMER
    return JSONResponse(result)


STATIC_DIR = Path(__file__).resolve().parent / "static"
STATIC_DIR.mkdir(parents=True, exist_ok=True)
app.mount("/", StaticFiles(directory=str(STATIC_DIR), html=True), name="static")

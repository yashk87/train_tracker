import re
import time
from typing import Any

from fastapi import FastAPI, HTTPException, Query
from playwright.async_api import async_playwright

app = FastAPI(title="RailPulse Free Playwright Backend", version="1.0.0")

# Simple in-memory cache: (from, to, date) -> (expires_at_epoch, payload)
_CACHE: dict[tuple[str, str, str], tuple[float, dict[str, Any]]] = {}
CACHE_TTL_SECONDS = 15 * 60


def parse_status_text(raw_text: str) -> tuple[str, str, int]:
    text = raw_text.strip()
    upper = text.upper()
    num_match = re.search(r"\d+", upper)
    count = int(num_match.group(0)) if num_match else 0

    if "AVL" in upper or "AVAILABLE" in upper or "CURR" in upper:
        return "AVAILABLE", (f"AVL-{count}" if count > 0 else text), max(count, 1)
    if "RAC" in upper:
        return "RAC", (f"RAC-{count}" if count > 0 else text), 0
    if "WL" in upper or "REGRET" in upper:
        return "WAITLIST", (f"WL-{count}" if count > 0 else text), 0
    return "NOT_AVAILABLE", (text or "N/A"), 0


async def scrape_trains_with_playwright(from_code: str, to_code: str, date_iso: str) -> list[dict[str, Any]]:
    # Format expected by ConfirmTkt public route page: DD-MM-YYYY
    yyyy, mm, dd = date_iso.split("-")
    url = f"https://www.confirmtkt.com/rbooking-d/trains/from/{from_code}/to/{to_code}/{dd}-{mm}-{yyyy}"

    async with async_playwright() as p:
        browser = await p.chromium.launch(headless=True)
        context = await browser.new_context(
            user_agent=(
                "Mozilla/5.0 (Windows NT 10.0; Win64; x64) "
                "AppleWebKit/537.36 (KHTML, like Gecko) Chrome/131.0.0.0 Safari/537.36"
            )
        )
        page = await context.new_page()
        try:
            await page.goto(url, wait_until="domcontentloaded", timeout=30_000)
            await page.wait_for_timeout(3_500)

            body_text = await page.inner_text("body")
            lower_body = body_text.lower()
            if "captcha" in lower_body or "verify you are human" in lower_body:
                raise HTTPException(
                    status_code=503,
                    detail="Target site requested CAPTCHA verification. Please try again later.",
                )

            # Extract train cards rendered on the page
            trains_data = await page.evaluate(
                """() => {
                    const cards = Array.from(document.querySelectorAll('[class*="train-card"], [class*="TrainCard"], .train-list-item, [data-train]'));
                    return cards.map(card => {
                        const text = card.innerText || '';
                        return { rawText: text };
                    });
                }"""
            )

            parsed_trains: list[dict[str, Any]] = []
            for entry in trains_data:
                raw = entry.get("rawText", "")
                lines = [ln.strip() for ln in raw.splitlines() if ln.strip()]
                if len(lines) < 3:
                    continue

                num_match = re.search(r"\b(\d{5})\b", raw)
                train_number = num_match.group(1) if num_match else "00000"
                train_name = lines[0] if num_match and train_number not in lines[0] else (lines[1] if len(lines) > 1 else lines[0])

                times = re.findall(r"\b(\d{2}:\d{2})\b", raw)
                dep_time = times[0] if len(times) >= 1 else "--:--"
                arr_time = times[1] if len(times) >= 2 else "--:--"

                dur_match = re.search(r"(\d+h\s*\d*m?)", raw, re.IGNORECASE)
                duration = dur_match.group(1) if dur_match else "--"

                classes: list[dict[str, Any]] = []
                for cls_code in ["SL", "3E", "3A", "2A", "1A", "CC", "EC", "2S"]:
                    cls_pattern = re.search(
                        rf"\b{cls_code}\b[^\n]*?\n?([^\n]*?(?:AVL|AVAILABLE|RAC|WL|RLWL|PQWL|REGRET)[^\n]*)",
                        raw,
                        re.IGNORECASE,
                    )
                    if cls_pattern:
                        status, raw_status, vacant = parse_status_text(cls_pattern.group(1))
                        fare_match = re.search(r"₹\s*(\d[\d,]*)", cls_pattern.group(0))
                        fare = int(fare_match.group(1).replace(",", "")) if fare_match else 0
                        classes.append(
                            {
                                "trainClass": cls_code,
                                "status": status,
                                "rawStatusText": raw_status,
                                "vacantCount": vacant,
                                "fareInr": fare,
                            }
                        )

                if train_number != "00000" or classes:
                    parsed_trains.append(
                        {
                            "trainNumber": train_number,
                            "trainName": train_name[:60],
                            "trainType": "Express",
                            "fromStation": from_code,
                            "toStation": to_code,
                            "departureTime": dep_time,
                            "arrivalTime": arr_time,
                            "duration": duration,
                            "travelDateIso": date_iso,
                            "classes": classes,
                        }
                    )

            return parsed_trains
        finally:
            await browser.close()


@app.get("/health")
async def health() -> dict[str, str]:
    return {"status": "ok"}


@app.get("/api/trains")
async def get_trains(
    from_code: str = Query(..., alias="from", min_length=2, max_length=6),
    to_code: str = Query(..., alias="to", min_length=2, max_length=6),
    date: str = Query(..., pattern=r"^\d{4}-\d{2}-\d{2}$"),
) -> dict[str, Any]:
    f = from_code.strip().upper()
    t = to_code.strip().upper()
    if f == t:
        raise HTTPException(status_code=400, detail="Origin and destination cannot be the same.")

    key = (f, t, date)
    now = time.time()
    cached = _CACHE.get(key)
    if cached and cached[0] > now:
        return cached[1]

    trains = await scrape_trains_with_playwright(f, t, date)
    if not trains:
        raise HTTPException(
            status_code=404,
            detail=f"No trains parsed for {f} -> {t} on {date}. The site layout may have changed or returned no trains.",
        )

    payload = {"from": f, "to": t, "date": date, "trains": trains}
    _CACHE[key] = (now + CACHE_TTL_SECONDS, payload)
    return payload

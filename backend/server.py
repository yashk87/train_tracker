import json
import os
import re
import time
from datetime import date as dt_date, timedelta
from pathlib import Path
from typing import Any

from fastapi import FastAPI, HTTPException, Query
from fastapi.responses import FileResponse
from fastapi.staticfiles import StaticFiles
from playwright.async_api import async_playwright

BASE_DIR = Path(__file__).resolve().parent
STATIC_DIR = BASE_DIR / "static"
STATIONS_FILE = BASE_DIR / "stations.json"

app = FastAPI(title="RailPulse Web", version="2.0.0")
if STATIC_DIR.exists():
    app.mount("/static", StaticFiles(directory=str(STATIC_DIR)), name="static")

_CACHE: dict[tuple[str, str, str, str], tuple[float, dict[str, Any]]] = {}
CACHE_TTL_SECONDS = 15 * 60


def load_stations() -> list[dict[str, str]]:
    if STATIONS_FILE.exists():
        return json.loads(STATIONS_FILE.read_text(encoding="utf-8"))
    return [
        {"c": "NDLS", "n": "New Delhi", "s": "Delhi"},
        {"c": "CSMT", "n": "Chhatrapati Shivaji Maharaj Terminus", "s": "Maharashtra"},
    ]


STATIONS = load_stations()


def parse_status_text(raw_text: str) -> tuple[str, str, int]:
    text = raw_text.strip()
    upper = text.upper()
    num_match = re.search(r"\d+", upper)
    count = int(num_match.group(0)) if num_match else 0

    if "AVL" in upper or "AVAILABLE" in upper or "CURR" in upper or "SEAT" in upper:
        return "AVAILABLE", (f"AVL-{count}" if count > 0 else text), max(count, 1)
    if "RAC" in upper:
        return "RAC", (f"RAC-{count}" if count > 0 else text), 0
    if "WL" in upper or "REGRET" in upper:
        return "WAITLIST", (f"WL-{count}" if count > 0 else text), 0
    return "NOT_AVAILABLE", (text or "N/A"), 0


def generate_demo_trains(from_code: str, to_code: str, date_iso: str) -> list[dict[str, Any]]:
    templates = [
        ("12951", "Tejas Rajdhani Express", "Rajdhani", "16:55", "08:32", "15h 37m", [("3A", 2150), ("2A", 3050), ("1A", 5120)]),
        ("22435", "Vande Bharat Express", "Vande Bharat", "06:00", "14:00", "8h 00m", [("CC", 1760), ("EC", 3310)]),
        ("12259", "Duronto Superfast", "Duronto", "20:15", "12:10", "15h 55m", [("SL", 690), ("3E", 1690), ("3A", 1840), ("2A", 2640)]),
        ("12627", "Superfast Express", "Superfast", "11:20", "05:45", "18h 25m", [("2S", 320), ("SL", 580), ("3A", 1560), ("2A", 2240)]),
    ]
    route_hash = sum(ord(c) for c in (from_code + to_code))
    day_seed = dt_date.fromisoformat(date_iso).toordinal()
    day_cycle = (route_hash + day_seed) % 5

    trains: list[dict[str, Any]] = []
    for idx, (num, name, ttype, dep, arr, dur, cls_list) in enumerate(templates):
        classes = []
        for c_idx, (code, fare) in enumerate(cls_list):
            roll = (route_hash * 31 + day_seed * 17 + idx * 13 + c_idx * 7) % 100
            if day_cycle in (0, 3):
                if roll < 18:
                    status, raw, vacant = "RAC", f"RAC-{(roll % 15) + 1}", 0
                else:
                    status, raw, vacant = "WAITLIST", f"WL-{(roll % 40) + 4}", 0
            elif day_cycle == 1:
                if roll < 55:
                    seats = (roll % 32) + 4
                    status, raw, vacant = "AVAILABLE", f"AVL-{seats}", seats
                else:
                    status, raw, vacant = "WAITLIST", f"WL-{(roll % 20) + 2}", 0
            else:
                if roll < 75:
                    seats = (roll % 58) + 8
                    status, raw, vacant = "AVAILABLE", f"AVL-{seats}", seats
                else:
                    status, raw, vacant = "RAC", f"RAC-{(roll % 10) + 1}", 0
            classes.append({
                "trainClass": code,
                "status": status,
                "rawStatusText": raw,
                "vacantCount": vacant,
                "fareInr": fare,
            })
        trains.append({
            "trainNumber": num,
            "trainName": name,
            "trainType": ttype,
            "fromStation": from_code,
            "toStation": to_code,
            "departureTime": dep,
            "arrivalTime": arr,
            "duration": dur,
            "travelDateIso": date_iso,
            "classes": classes,
        })
    return trains


async def scrape_trains_with_playwright(from_code: str, to_code: str, date_iso: str) -> tuple[list[dict[str, Any]], str]:
    yyyy, mm, dd = date_iso.split("-")
    url = f"https://www.confirmtkt.com/rbooking-d/trains/from/{from_code}/to/{to_code}/{dd}-{mm}-{yyyy}"

    async with async_playwright() as p:
        browser = await p.chromium.launch(
            headless=True,
            args=["--no-sandbox", "--disable-dev-shm-usage", "--disable-gpu"],
        )
        context = await browser.new_context(
            user_agent=(
                "Mozilla/5.0 (Windows NT 10.0; Win64; x64) "
                "AppleWebKit/537.36 (KHTML, like Gecko) Chrome/131.0.0.0 Safari/537.36"
            )
        )
        page = await context.new_page()
        try:
            await page.goto(url, wait_until="domcontentloaded", timeout=30_000)
            try:
                await page.wait_for_function(
                    "() => /\\b\\d{5}\\b/.test(document.body.innerText || '')",
                    timeout=12_000,
                )
            except Exception:
                pass

            body_text = await page.inner_text("body")
            lower_body = body_text.lower()
            if "captcha" in lower_body or "verify you are human" in lower_body:
                raise HTTPException(
                    status_code=503,
                    detail="Target site requested CAPTCHA verification. Try again later or use Demo Mode.",
                )
            if "access denied" in lower_body or "attention required" in lower_body:
                raise HTTPException(
                    status_code=503,
                    detail="Target site blocked the cloud server IP. Run locally on your PC or use Demo Mode.",
                )

            trains_data = []
            # Split body text into per-train blocks starting with a 5-digit train number
            train_blocks = re.split(r"(?=(?:^|\n)\d{5}[^\d\n])", body_text)
            for block in train_blocks:
                block = block.strip()
                header_match = re.match(r"^(\d{5})\s*([^\n]+)", block)
                if not header_match:
                    continue

                train_number = header_match.group(1)
                train_name = header_match.group(2).strip()

                times = re.findall(r"\b(\d{2}:\d{2})\b", block)
                dep_time = times[0] if len(times) >= 1 else "--:--"
                arr_time = times[1] if len(times) >= 2 else "--:--"

                dur_match = re.search(r"\b(\d{1,2}h\s*\d{1,2}m?)\b", block, re.IGNORECASE)
                duration = dur_match.group(1) if dur_match else "--"

                classes: list[dict[str, Any]] = []
                # Match optional "X mins/hrs/days ago" before class code, fare, and status
                cls_matches = re.finditer(
                    r"(?:(\d+\s+(?:min|mins|hr|hrs|day|days)\s+ago)\s*\n\s*)?(SL|3E|3A|2A|1A|CC|EC|2S)(?:\s*Tatkal)?\s*\n\s*₹\s*([\d,]+)\s*\n\s*([^\n]+)",
                    block,
                    re.IGNORECASE,
                )
                seen_classes: set[str] = set()
                for m in cls_matches:
                    updated_ago = (m.group(1) or "").strip()
                    cls_code = m.group(2).upper()
                    is_tatkal = "tatkal" in m.group(0).lower()
                    if is_tatkal and cls_code in seen_classes:
                        continue
                    seen_classes.add(cls_code)
                    fare = int(m.group(3).replace(",", ""))
                    status_line = m.group(4).strip()
                    status, raw_status, vacant = parse_status_text(status_line)
                    classes.append({
                        "trainClass": cls_code,
                        "status": status,
                        "rawStatusText": raw_status if not is_tatkal else f"{raw_status} (TQ)",
                        "vacantCount": vacant,
                        "fareInr": fare,
                        "updatedAgo": updated_ago,
                    })

                trains_data.append({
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
                })

            if not trains_data:
                title = await page.title()
                snippet = " ".join(body_text.split())[:180]
                return [], f"title='{title}' url='{page.url}' body='{snippet}'"
            return trains_data, ""
        finally:
            await browser.close()


async def fetch_trains_cached(from_code: str, to_code: str, date_iso: str, mode: str, force_fresh: bool = False) -> list[dict[str, Any]]:
    key = (from_code, to_code, date_iso, mode)
    now = time.time()
    if not force_fresh:
        cached = _CACHE.get(key)
        if cached and cached[0] > now:
            return cached[1]["trains"]

    if mode == "demo":
        trains = generate_demo_trains(from_code, to_code, date_iso)
    else:
        days_ahead = (dt_date.fromisoformat(date_iso) - dt_date.today()).days
        if days_ahead > 60:
            raise HTTPException(
                status_code=400,
                detail=f"Indian Railways bookings open 60 days in advance ({date_iso} is {days_ahead} days ahead). Pick a date within the next 60 days.",
            )
        trains, debug_info = await scrape_trains_with_playwright(from_code, to_code, date_iso)
        if not trains:
            raise HTTPException(
                status_code=404,
                detail=f"No trains found for {from_code} -> {to_code} on {date_iso}. Page info: {debug_info}",
            )

    _CACHE[key] = (now + CACHE_TTL_SECONDS, {"trains": trains})
    return trains


@app.get("/")
async def index() -> FileResponse:
    return FileResponse(str(STATIC_DIR / "index.html"))


@app.get("/health")
async def health() -> dict[str, Any]:
    return {"status": "ok", "stationsCount": len(STATIONS)}


@app.get("/api/stations")
async def search_stations(q: str = Query("", max_length=60), limit: int = Query(50, ge=1, le=200)) -> dict[str, Any]:
    query = q.strip().lower()
    if not query:
        return {"total": len(STATIONS), "stations": STATIONS[:limit]}

    exact, starts_code, starts_name, contains = [], [], [], []
    for st in STATIONS:
        c = st["c"].lower()
        n = st["n"].lower()
        s = st.get("s", "").lower()
        if c == query:
            exact.append(st)
        elif c.startswith(query):
            starts_code.append(st)
        elif n.startswith(query):
            starts_name.append(st)
        elif query in c or query in n or query in s:
            contains.append(st)

    matches = (exact + starts_code + starts_name + contains)[:limit]
    return {"total": len(STATIONS), "stations": matches}


@app.get("/api/trains")
async def get_trains(
    from_code: str = Query(..., alias="from", min_length=2, max_length=6),
    to_code: str = Query(..., alias="to", min_length=2, max_length=6),
    date: str = Query(..., pattern=r"^\d{4}-\d{2}-\d{2}$"),
    mode: str = Query("live", pattern=r"^(live|demo)$"),
) -> dict[str, Any]:
    f = from_code.strip().upper()
    t = to_code.strip().upper()
    if f == t:
        raise HTTPException(status_code=400, detail="Origin and destination cannot be the same.")

    trains = await fetch_trains_cached(f, t, date, mode, force_fresh=(mode == "live"))
    # Sort confirmed available seats first
    trains_sorted = sorted(
        trains,
        key=lambda tr: (
            -sum(c["vacantCount"] for c in tr["classes"] if c["status"] == "AVAILABLE"),
            -sum(1 for c in tr["classes"] if c["status"] == "RAC"),
            tr["departureTime"],
        ),
    )

    total_vacant = sum(
        c["vacantCount"]
        for tr in trains_sorted
        for c in tr["classes"]
        if c["status"] == "AVAILABLE"
    )
    return {
        "from": f,
        "to": t,
        "date": date,
        "mode": mode,
        "totalVacantSeats": total_vacant,
        "trains": trains_sorted,
    }


@app.get("/api/recommendations")
async def get_recommendations(
    from_code: str = Query(..., alias="from", min_length=2, max_length=6),
    to_code: str = Query(..., alias="to", min_length=2, max_length=6),
    date: str = Query(..., pattern=r"^\d{4}-\d{2}-\d{2}$"),
    mode: str = Query("live", pattern=r"^(live|demo)$"),
) -> dict[str, Any]:
    f = from_code.strip().upper()
    t = to_code.strip().upper()
    target = dt_date.fromisoformat(date)
    today = dt_date.today()

    recs = []
    for offset in [-2, -1, 1, 2]:
        cand = target + timedelta(days=offset)
        if cand < today:
            continue
        try:
            trains = await fetch_trains_cached(f, t, cand.isoformat(), mode)
            vacant = sum(
                c["vacantCount"]
                for tr in trains
                for c in tr["classes"]
                if c["status"] == "AVAILABLE"
            )
            avail_trains = sum(
                1 for tr in trains if any(c["status"] == "AVAILABLE" and c["vacantCount"] > 0 for c in tr["classes"])
            )
            if vacant > 0:
                best_classes = sorted({
                    c["trainClass"]
                    for tr in trains
                    for c in tr["classes"]
                    if c["status"] == "AVAILABLE" and c["vacantCount"] > 0
                })[:3]
                train_details = []
                for tr in trains:
                    avl_cls = [
                        f"{c['trainClass']}: {c['vacantCount']}"
                        for c in tr["classes"]
                        if c["status"] == "AVAILABLE" and c["vacantCount"] > 0
                    ]
                    if avl_cls:
                        train_details.append(f"{tr['trainNumber']} {tr['trainName']} ({', '.join(avl_cls)})")
                recs.append({
                    "dateIso": cand.isoformat(),
                    "dayOffset": offset,
                    "availableTrainsCount": avail_trains,
                    "totalVacantSeats": vacant,
                    "bestClassesSummary": ", ".join(best_classes),
                    "trainDetails": train_details,
                })
        except HTTPException:
            continue

    recs.sort(key=lambda r: (abs(r["dayOffset"]), -r["totalVacantSeats"]))
    return {"recommendations": recs}

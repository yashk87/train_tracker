import json
import re
import time
from datetime import date as dt_date, datetime, timedelta
from pathlib import Path
from typing import Any

import httpx
from fastapi import FastAPI, HTTPException, Query
from fastapi.responses import FileResponse
from fastapi.staticfiles import StaticFiles

BASE_DIR = Path(__file__).resolve().parent
STATIC_DIR = BASE_DIR / "static"
STATIONS_FILE = BASE_DIR / "stations.json"

app = FastAPI(title="RailPulse Web", version="3.0.0")
if STATIC_DIR.exists():
    app.mount("/static", StaticFiles(directory=str(STATIC_DIR)), name="static")

_CACHE: dict[tuple[str, str, str, str], tuple[float, dict[str, Any]]] = {}
CACHE_TTL_SECONDS = 5 * 60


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


def format_cache_age(cache_time_iso: str | None) -> str:
    if not cache_time_iso:
        return ""
    try:
        dt = datetime.fromisoformat(cache_time_iso.split(".")[0])
        diff_mins = max(0, int((datetime.now() - dt).total_seconds() // 60))
        if diff_mins < 60:
            return f"{diff_mins}m ago"
        diff_hrs = diff_mins // 60
        if diff_hrs < 24:
            return f"{diff_hrs}h ago"
        return f"{diff_hrs // 24}d ago"
    except Exception:
        return ""


def format_duration(duration_val: Any) -> str:
    if isinstance(duration_val, int):
        return f"{duration_val // 60}h {duration_val % 60}m"
    if isinstance(duration_val, str) and duration_val.strip():
        return duration_val.strip()
    return "--"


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
                "updatedAgo": "Demo",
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


async def fetch_live_trains_api(from_code: str, to_code: str, date_iso: str) -> list[dict[str, Any]]:
    yyyy, mm, dd = date_iso.split("-")
    url = "https://cttrainsapi.confirmtkt.com/api/v1/trains/search"
    params = {
        "sourceStationCode": from_code,
        "destinationStationCode": to_code,
        "addAvailabilityCache": "true",
        "excludeMultiTicketAlternates": "false",
        "excludeBoostAlternates": "false",
        "sortBy": "DEFAULT",
        "dateOfJourney": f"{dd}-{mm}-{yyyy}",
        "enableNearby": "true",
        "showPredictionGlobal": "true",
    }
    headers = {
        "User-Agent": "Mozilla/5.0 (Windows NT 10.0; Win64; x64) AppleWebKit/537.36 (KHTML, like Gecko) Chrome/131.0.0.0 Safari/537.36",
        "Origin": "https://www.confirmtkt.com",
        "Referer": "https://www.confirmtkt.com/",
        "Accept": "application/json",
    }

    async with httpx.AsyncClient(timeout=15.0) as client:
        resp = await client.get(url, params=params, headers=headers)

    if resp.status_code != 200:
        raise HTTPException(
            status_code=502,
            detail=f"Upstream train API returned HTTP {resp.status_code}.",
        )

    payload = resp.json()
    data = payload.get("data") or {}
    err_msg = data.get("errorMessage")
    train_list = data.get("trainList") or []

    if not train_list and err_msg:
        raise HTTPException(status_code=404, detail=str(err_msg))

    parsed_trains: list[dict[str, Any]] = []
    for item in train_list:
        avl_cache = item.get("availabilityCache") or {}
        ordered_codes = item.get("avlClassesSorted") or item.get("avlClasses") or list(avl_cache.keys())
        classes: list[dict[str, Any]] = []

        for cls_code in ordered_codes:
            info = avl_cache.get(cls_code)
            if not isinstance(info, dict):
                continue
            raw_avail = str(info.get("availabilityDisplayName") or info.get("availability") or "N/A")
            status, raw_status, vacant = parse_status_text(raw_avail)
            fare_raw = info.get("fare", 0)
            fare = int(float(fare_raw)) if str(fare_raw).replace(".", "", 1).isdigit() else 0
            classes.append({
                "trainClass": str(cls_code).upper(),
                "status": status,
                "rawStatusText": raw_status,
                "vacantCount": vacant,
                "fareInr": fare,
                "updatedAgo": format_cache_age(info.get("cacheTime")),
            })

        parsed_trains.append({
            "trainNumber": str(item.get("trainNumber", "")),
            "trainName": str(item.get("trainName", "Express")),
            "trainType": str(item.get("trainType", "Express")),
            "fromStation": str(item.get("fromStnCode", from_code)),
            "toStation": str(item.get("toStnCode", to_code)),
            "departureTime": str(item.get("departureTime", "--:--")),
            "arrivalTime": str(item.get("arrivalTime", "--:--")),
            "duration": format_duration(item.get("duration")),
            "travelDateIso": date_iso,
            "classes": classes,
        })

    return parsed_trains


async def fetch_trains_cached(
    from_code: str,
    to_code: str,
    date_iso: str,
    mode: str,
    force_fresh: bool = False,
) -> list[dict[str, Any]]:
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
                detail=f"Indian Railways bookings open 60 days in advance ({date_iso} is {days_ahead} days ahead).",
            )
        trains = await fetch_live_trains_api(from_code, to_code, date_iso)
        if not trains:
            raise HTTPException(
                status_code=404,
                detail=f"No trains found for {from_code} -> {to_code} on {date_iso}.",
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
        if cand < today or (cand - today).days > 60:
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

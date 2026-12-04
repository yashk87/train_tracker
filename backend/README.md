# RailPulse Free Self-Hosted Playwright Backend

100% free Python + FastAPI + Playwright service that fetches train availability for the **RailPulse** Android app.

## Setup & Run (3 Commands)

```powershell
cd "c:\train tracker\backend"
pip install -r requirements.txt
playwright install chromium
uvicorn server:app --host 0.0.0.0 --port 8000
```

## Connect from Your Android Phone (Same Wi-Fi)
1. Find your PC's local IPv4 address:
   ```powershell
   ipconfig
   ```
   Look for `IPv4 Address` (e.g. `192.168.1.5`).
2. Open **RailPulse** on your phone → **Settings** → **Self-Hosted Playwright Backend (100% Free)**.
3. Enter `http://192.168.1.5:8000` (using your PC's IP) and tap **Save Data Source**.

You can also deploy `backend/` to any free Python host (like Render or Railway) if you want access outside your home Wi-Fi.

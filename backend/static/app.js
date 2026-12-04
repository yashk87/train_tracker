const state = {
  fromCode: "NDLS",
  toCode: "CSMT",
  fromLabel: "NDLS — New Delhi",
  toLabel: "CSMT — Mumbai CSMT",
  date: new Date(Date.now() + 86400000).toISOString().slice(0, 10),
  mode: "live",
  onlyAvailableOrRac: true,
  classFilter: "",
  nameFilter: "",
  trains: [],
};

const el = (id) => document.getElementById(id);

function formatShortDate(iso) {
  const d = new Date(iso + "T00:00:00");
  return d.toLocaleDateString("en-IN", { weekday: "short", day: "2-digit", month: "short" });
}

function init() {
  el("fromInput").value = state.fromLabel;
  el("toInput").value = state.toLabel;
  el("dateInput").value = state.date;
  updateHeader();
  renderDateStrip();

  setupAutocomplete("fromInput", "fromDropdown", (st) => {
    state.fromCode = st.c;
    state.fromLabel = `${st.c} — ${st.n}`;
    el("fromInput").value = state.fromLabel;
    updateHeader();
  });

  setupAutocomplete("toInput", "toDropdown", (st) => {
    state.toCode = st.c;
    state.toLabel = `${st.c} — ${st.n}`;
    el("toInput").value = state.toLabel;
    updateHeader();
  });

  el("toggleSearchBtn").addEventListener("click", () => {
    el("searchDrawer").classList.toggle("collapsed");
  });

  el("swapBtn").addEventListener("click", () => {
    [state.fromCode, state.toCode] = [state.toCode, state.fromCode];
    [state.fromLabel, state.toLabel] = [state.toLabel, state.fromLabel];
    el("fromInput").value = state.fromLabel;
    el("toInput").value = state.toLabel;
    updateHeader();
  });

  el("dateInput").addEventListener("change", (e) => {
    if (!e.target.value) return;
    state.date = e.target.value;
    updateHeader();
    renderDateStrip();
  });

  el("modeCheckbox").addEventListener("change", (e) => {
    state.mode = e.target.checked ? "demo" : "live";
    el("modeLabel").textContent = e.target.checked ? "Demo" : "Live";
  });

  el("availRacToggle").addEventListener("click", () => {
    state.onlyAvailableOrRac = !state.onlyAvailableOrRac;
    el("availRacToggle").classList.toggle("active", state.onlyAvailableOrRac);
    renderTrains();
  });

  el("classSelect").addEventListener("change", (e) => {
    state.classFilter = e.target.value;
    renderTrains();
  });

  el("trainFilterInput").addEventListener("input", (e) => {
    state.nameFilter = e.target.value.trim().toLowerCase();
    renderTrains();
  });

  el("searchBtn").addEventListener("click", () => runSearch());
}

function updateHeader() {
  el("headerRoute").textContent = `${state.fromCode} → ${state.toCode}`;
  el("headerDateSub").textContent = formatShortDate(state.date);
}

function renderDateStrip() {
  const strip = el("dateStrip");
  strip.innerHTML = "";
  const base = new Date();
  for (let i = 0; i < 7; i++) {
    const d = new Date(base.getTime() + i * 86400000);
    const iso = d.toISOString().slice(0, 10);
    const btn = document.createElement("button");
    btn.className = `date-chip ${state.date === iso ? "active" : ""}`;
    btn.textContent = formatShortDate(iso);
    btn.addEventListener("click", () => {
      state.date = iso;
      el("dateInput").value = iso;
      updateHeader();
      renderDateStrip();
      runSearch();
    });
    strip.appendChild(btn);
  }
}

function setupAutocomplete(inputId, dropdownId, onSelect) {
  const input = el(inputId);
  const dropdown = el(dropdownId);
  let timer = null;

  input.addEventListener("input", () => {
    clearTimeout(timer);
    timer = setTimeout(async () => {
      const q = input.value.trim();
      const res = await fetch(`/api/stations?q=${encodeURIComponent(q)}&limit=40`);
      const data = await res.json();
      dropdown.innerHTML = "";
      if (!data.stations.length) {
        dropdown.classList.add("hidden");
        return;
      }
      data.stations.forEach((st) => {
        const item = document.createElement("div");
        item.className = "dropdown-item";
        item.textContent = `${st.c} — ${st.n}${st.s ? ` (${st.s})` : ""}`;
        item.addEventListener("click", () => {
          onSelect(st);
          dropdown.classList.add("hidden");
        });
        dropdown.appendChild(item);
      });
      dropdown.classList.remove("hidden");
    }, 150);
  });

  document.addEventListener("click", (e) => {
    if (!input.contains(e.target) && !dropdown.contains(e.target)) {
      dropdown.classList.add("hidden");
    }
  });
}

function showBanner(msg, kind = "info") {
  const b = el("statusBanner");
  b.textContent = msg;
  b.className = `status-banner ${kind}`;
  b.classList.remove("hidden");
}

async function runSearch() {
  showBanner("Checking live trains & nearby dates...", "info");
  el("nearbyDatesBox").classList.add("hidden");
  el("trainsList").innerHTML = "";

  try {
    const url = `/api/trains?from=${encodeURIComponent(state.fromCode)}&to=${encodeURIComponent(state.toCode)}&date=${encodeURIComponent(state.date)}&mode=${state.mode}`;
    const res = await fetch(url);
    const data = await res.json();
    if (!res.ok) {
      showBanner(data.detail || "Failed to fetch trains.", "error");
      return;
    }

    state.trains = data.trains || [];
    el("statusBanner").classList.add("hidden");
    renderTrains();
    loadNearbyDates();
  } catch (err) {
    showBanner(`Error: ${err.message}`, "error");
  }
}

async function loadNearbyDates() {
  try {
    const url = `/api/recommendations?from=${encodeURIComponent(state.fromCode)}&to=${encodeURIComponent(state.toCode)}&date=${encodeURIComponent(state.date)}&mode=${state.mode}`;
    const res = await fetch(url);
    if (!res.ok) return;
    const data = await res.json();
    const recs = data.recommendations || [];
    const grid = el("nearbyGrid");
    grid.innerHTML = "";
    if (!recs.length) return;

    recs.forEach((r) => {
      const tile = document.createElement("div");
      tile.className = "nearby-tile";
      tile.innerHTML = `
        <div class="nearby-tile-date">${formatShortDate(r.dateIso)}</div>
        <div class="nearby-tile-seats">${r.totalVacantSeats} Vacant (${r.availableTrainsCount} trains)</div>
        <div class="nearby-tile-cls">${r.bestClassesSummary}</div>
      `;
      tile.addEventListener("click", () => {
        state.date = r.dateIso;
        el("dateInput").value = r.dateIso;
        updateHeader();
        renderDateStrip();
        runSearch();
      });
      grid.appendChild(tile);
    });
    el("nearbyDatesBox").classList.remove("hidden");
  } catch {
    // ignore secondary nearby errors
  }
}

function renderTrains() {
  const list = el("trainsList");
  list.innerHTML = "";

  const visibleTrains = state.trains
    .map((tr) => {
      let classes = tr.classes || [];
      if (state.onlyAvailableOrRac) {
        classes = classes.filter((c) => c.status === "AVAILABLE" || c.status === "RAC");
      }
      if (state.classFilter) {
        classes = classes.filter((c) => c.trainClass === state.classFilter);
      }
      return { ...tr, visibleClasses: classes };
    })
    .filter((tr) => {
      if (state.nameFilter) {
        const hay = `${tr.trainNumber} ${tr.trainName}`.toLowerCase();
        if (!hay.includes(state.nameFilter)) return false;
      }
      return tr.visibleClasses.length > 0;
    });

  el("trainCountPill").textContent = `(${visibleTrains.length})`;

  if (!visibleTrains.length) {
    const empty = document.createElement("div");
    empty.className = "empty-state";
    empty.innerHTML = state.trains.length
      ? `<strong>No Available or RAC seats on ${formatShortDate(state.date)}</strong><br/><small>Check the nearby dates above or tap "Available & RAC" filter to view waitlisted trains.</small>`
      : `<strong>Tap "Find Seats" above to load trains.</strong>`;
    list.appendChild(empty);
    return;
  }

  visibleTrains.forEach((tr) => {
    const card = document.createElement("article");
    card.className = "train-card";

    const tilesHtml = tr.visibleClasses
      .map(
        (c) => `
        <div class="seat-tile ${c.status}">
          <div class="tile-top">
            <span>${c.trainClass}</span>
            <span>${c.fareInr ? `₹${c.fareInr}` : ""}</span>
          </div>
          <div class="tile-status">${c.rawStatusText}</div>
          ${c.updatedAgo ? `<div style="font-size:0.68rem;opacity:0.75;margin-top:2px">${c.updatedAgo}</div>` : ""}
        </div>
      `
      )
      .join("");

    card.innerHTML = `
      <div class="train-head">
        <div>
          <div class="train-num">${tr.trainNumber}</div>
          <div class="train-name">${tr.trainName}</div>
        </div>
      </div>
      <div class="train-timing">
        <div class="time-col">
          <span class="time-val">${tr.departureTime}</span>
          <span class="station-lbl">${tr.fromStation}</span>
        </div>
        <div class="dur-line">${tr.duration}</div>
        <div class="time-col right">
          <span class="time-val">${tr.arrivalTime}</span>
          <span class="station-lbl">${tr.toStation}</span>
        </div>
      </div>
      <div class="tiles-row">${tilesHtml}</div>
    `;
    list.appendChild(card);
  });
}

document.addEventListener("DOMContentLoaded", init);

// Tab navigation
const tabs = document.querySelectorAll(".tab");
const panels = document.querySelectorAll(".tab-panel");

function switchTab(tabName) {
  tabs.forEach((t) => t.classList.toggle("active", t.dataset.tab === tabName));
  panels.forEach((p) => p.classList.toggle("active", p.id === `tab-${tabName}`));
}

tabs.forEach((t) => t.addEventListener("click", () => switchTab(t.dataset.tab)));

// Media & file state
let allFiles = [];
let mediaFiles = [];
let currentMediaIndex = -1;
let activeMediaEl = null;

const playerBox = document.getElementById("playerBox");
const playerControls = document.getElementById("playerControls");
const nowSelectedLabel = document.getElementById("nowSelectedLabel");
const mediaCountLabel = document.getElementById("mediaCountLabel");
const mediaList = document.getElementById("mediaList");
const speedSelect = document.getElementById("speedSelect");
const loopToggle = document.getElementById("loopToggle");

const fileInput = document.getElementById("fileInput");
const uploadBtn = document.getElementById("uploadBtn");
const uploadStatus = document.getElementById("uploadStatus");
const fileSearch = document.getElementById("fileSearch");
const fileList = document.getElementById("fileList");

const nowPlayingList = document.getElementById("nowPlayingList");
const liveCountBadge = document.getElementById("liveCountBadge");
const refreshAllBtn = document.getElementById("refreshAllBtn");

function isVideo(name) {
  return /\.(mp4|webm)$/i.test(name);
}

function isAudio(name) {
  return /\.(mp3|wav|ogg)$/i.test(name);
}

function isMedia(name) {
  return isVideo(name) || isAudio(name);
}

function playMedia(name) {
  const idx = mediaFiles.indexOf(name);
  if (idx !== -1) {
    currentMediaIndex = idx;
  }

  const url = `/files/${encodeURIComponent(name)}`;
  playerBox.classList.remove("empty");
  playerBox.innerHTML = "";

  const el = document.createElement(isVideo(name) ? "video" : "audio");
  el.src = url;
  el.controls = true;
  el.autoplay = true;
  el.playbackRate = parseFloat(speedSelect.value);
  el.loop = loopToggle.checked;
  el.addEventListener("ended", () => {
    if (!el.loop && mediaFiles.length > 1) {
      playByOffset(1);
    }
  });

  playerBox.appendChild(el);
  activeMediaEl = el;
  playerControls.hidden = false;
  nowSelectedLabel.textContent = `Playing: ${name}`;
  switchTab("media");
}

function playByOffset(delta) {
  if (mediaFiles.length === 0) return;
  const next = (currentMediaIndex + delta + mediaFiles.length) % mediaFiles.length;
  playMedia(mediaFiles[next]);
}

document.getElementById("prevTrackBtn").addEventListener("click", () => playByOffset(-1));
document.getElementById("nextTrackBtn").addEventListener("click", () => playByOffset(1));
document.getElementById("back10Btn").addEventListener("click", () => {
  if (activeMediaEl) activeMediaEl.currentTime = Math.max(0, activeMediaEl.currentTime - 10);
});
document.getElementById("fwd10Btn").addEventListener("click", () => {
  if (activeMediaEl) activeMediaEl.currentTime += 10;
});
speedSelect.addEventListener("change", () => {
  if (activeMediaEl) activeMediaEl.playbackRate = parseFloat(speedSelect.value);
});
loopToggle.addEventListener("change", () => {
  if (activeMediaEl) activeMediaEl.loop = loopToggle.checked;
});

function renderMediaLibrary() {
  mediaFiles = allFiles.filter(isMedia);
  mediaCountLabel.textContent = `${mediaFiles.length} item${mediaFiles.length === 1 ? "" : "s"}`;
  mediaList.innerHTML = "";

  if (mediaFiles.length === 0) {
    mediaList.innerHTML = `<li class="item-row"><span class="muted">No video/audio files in uploads/ yet.</span></li>`;
    return;
  }

  for (const name of mediaFiles) {
    const li = document.createElement("li");
    li.className = "item-row";

    const label = document.createElement("span");
    label.textContent = `${isVideo(name) ? "[Video]" : "[Audio]"} ${name}`;
    li.appendChild(label);

    const btn = document.createElement("button");
    btn.type = "button";
    btn.textContent = "Play";
    btn.addEventListener("click", () => playMedia(name));
    li.appendChild(btn);

    mediaList.appendChild(li);
  }
}

function renderFileList() {
  const query = fileSearch.value.trim().toLowerCase();
  const filtered = allFiles.filter((name) => name.toLowerCase().includes(query));
  fileList.innerHTML = "";

  if (filtered.length === 0) {
    fileList.innerHTML = `<li class="item-row"><span class="muted">No matching files.</span></li>`;
    return;
  }

  for (const name of filtered) {
    const li = document.createElement("li");
    li.className = "item-row";

    const a = document.createElement("a");
    a.href = `/files/${encodeURIComponent(name)}`;
    a.textContent = name;
    if (!isMedia(name)) {
      a.download = name;
    }
    li.appendChild(a);

    if (isMedia(name)) {
      const btn = document.createElement("button");
      btn.type = "button";
      btn.textContent = "Stream";
      btn.addEventListener("click", () => playMedia(name));
      li.appendChild(btn);
    }

    fileList.appendChild(li);
  }
}

fileSearch.addEventListener("input", renderFileList);

async function refreshFiles() {
  try {
    const res = await fetch("/files");
    if (res.status === 401) {
      fileList.innerHTML = `<li class="item-row"><span class="muted">Locked (401): enter PIN (default: 1234) and click Refresh.</span></li>`;
      mediaList.innerHTML = fileList.innerHTML;
      return;
    }
    if (!res.ok) return;
    allFiles = await res.json();
    renderMediaLibrary();
    renderFileList();
  } catch (err) {
    uploadStatus.textContent = `Could not load files: ${err.message}`;
  }
}

uploadBtn.addEventListener("click", async () => {
  const file = fileInput.files[0];
  if (!file) {
    uploadStatus.textContent = "Choose a file first.";
    return;
  }
  uploadStatus.textContent = `Uploading ${file.name}...`;
  try {
    const res = await fetch(`/files/${encodeURIComponent(file.name)}`, {
      method: "POST",
      body: file,
    });
    uploadStatus.textContent = res.ok
      ? `Uploaded ${file.name} (${res.status} ${res.statusText})`
      : `Upload failed: ${res.status} ${res.statusText}`;
    fileInput.value = "";
    await refreshFiles();
  } catch (err) {
    uploadStatus.textContent = `Upload error: ${err.message}`;
  }
});

// Live Now Playing on Server
async function refreshNowPlaying() {
  try {
    const res = await fetch("/now-playing");
    if (res.status === 401) {
      liveCountBadge.textContent = "Locked";
      nowPlayingList.innerHTML = `<p class="muted">Enter PIN (default: 1234) to view live streams.</p>`;
      return;
    }
    if (!res.ok) return;
    const data = await res.json();
    liveCountBadge.textContent = `${data.activeCount} Playing Now`;

    if (data.streams.length === 0) {
      nowPlayingList.innerHTML = `<p class="muted">No video or audio is currently being streamed on the server.</p>`;
      return;
    }

    nowPlayingList.innerHTML = "";
    for (const s of data.streams) {
      const card = document.createElement("div");
      card.className = "stream-card";

      const top = document.createElement("div");
      top.className = "row";
      top.style.justifyContent = "space-between";

      const title = document.createElement("strong");
      title.textContent = `[${s.mediaType.toUpperCase()}] ${s.fileName}`;
      top.appendChild(title);

      const watchBtn = document.createElement("button");
      watchBtn.type = "button";
      watchBtn.textContent = "Watch / Listen Here";
      watchBtn.addEventListener("click", () => playMedia(s.fileName));
      top.appendChild(watchBtn);

      const meta = document.createElement("span");
      meta.className = "muted";
      meta.textContent = `Client: ${s.client} • Position: ${s.percent.toFixed(1)}% • Updated ${s.secondsAgo}s ago`;

      const track = document.createElement("div");
      track.className = "progress-track";
      const fill = document.createElement("div");
      fill.className = "progress-fill";
      fill.style.width = `${Math.min(100, Math.max(2, s.percent))}%`;
      track.appendChild(fill);

      card.appendChild(top);
      card.appendChild(meta);
      card.appendChild(track);
      nowPlayingList.appendChild(card);
    }
  } catch (err) {
    nowPlayingList.innerHTML = `<p class="muted">Error checking live streams: ${err.message}</p>`;
  }
}

// Pastebin & URL Shortener
const pasteInput = document.getElementById("pasteInput");
const pasteBtn = document.getElementById("pasteBtn");
const pasteResult = document.getElementById("pasteResult");
const pasteHistory = document.getElementById("pasteHistory");

pasteBtn.addEventListener("click", async () => {
  const text = pasteInput.value.trim();
  if (!text) {
    pasteResult.textContent = "Enter a URL or text first.";
    return;
  }
  try {
    const res = await fetch("/paste", { method: "POST", body: text });
    if (!res.ok) {
      pasteResult.textContent = `Failed: ${res.status} ${res.statusText}`;
      return;
    }
    const shortPath = await res.text();
    const fullUrl = `${location.origin}${shortPath}`;
    pasteResult.innerHTML = `Saved! <a href="${shortPath}" target="_blank" style="color:#38bdf8">${fullUrl}</a>`;

    const li = document.createElement("li");
    li.className = "item-row";
    li.innerHTML = `<a href="${shortPath}" target="_blank">${fullUrl}</a><span class="muted">${text.slice(0, 40)}${text.length > 40 ? "..." : ""}</span>`;
    pasteHistory.prepend(li);
    pasteInput.value = "";
  } catch (err) {
    pasteResult.textContent = `Error: ${err.message}`;
  }
});

// Live PC Stats
async function refreshStats() {
  try {
    const res = await fetch("/stats");
    if (!res.ok) return;
    const s = await res.json();
    document.getElementById("statUptime").textContent = `${s.uptimeSeconds}s`;
    document.getElementById("statClients").textContent = `${s.activeClients}`;
    document.getElementById("statRequests").textContent = `${s.totalRequests}`;
    document.getElementById("statMemory").textContent = `${s.usedMemoryMB} / ${s.maxMemoryMB} MB`;
    document.getElementById("statDisk").textContent = `${s.freeDiskGB} / ${s.totalDiskGB} GB`;
    document.getElementById("statCpu").textContent = s.cpuLoadPercent >= 0 ? `${s.cpuLoadPercent.toFixed(1)}%` : "N/A";
  } catch (_) {}
}

// Endpoint Tester
const echoInput = document.getElementById("echoInput");
const output = document.getElementById("output");

async function callEndpoint(url) {
  output.textContent = `Fetching ${url}...`;
  try {
    const res = await fetch(url);
    const text = await res.text();
    output.textContent = `GET ${url} -> ${res.status} ${res.statusText}\n\n${text}`;
  } catch (err) {
    output.textContent = `Request failed: ${err.message}`;
  }
}

document.getElementById("echoBtn").addEventListener("click", () => {
  callEndpoint(`/echo/${encodeURIComponent(echoInput.value.trim() || "hello")}`);
});
document.getElementById("uaBtn").addEventListener("click", () => callEndpoint("/user-agent"));

refreshAllBtn.addEventListener("click", () => {
  refreshFiles();
  refreshNowPlaying();
  refreshStats();
});

refreshFiles();
refreshNowPlaying();
refreshStats();
setInterval(refreshNowPlaying, 2000);
setInterval(refreshStats, 2000);

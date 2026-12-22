// Local resources by default. Remote media requires explicit HTTPS origins
// on that acquisition, even if another consumer already cached the bytes.
const tickets = new Map();
let sequence = 0;
const imageTypes = new Set(["image/png", "image/jpeg", "image/webp", "image/gif"]);
const videoTypes = new Set(["video/mp4", "video/webm"]);
const maxImage = 12 * 1024 * 1024;
const maxVideo = 64 * 1024 * 1024;

export function lease(file) {
  const video = videoTypes.has(file.type);
  if (!video && !imageTypes.has(file.type)) throw Error("不支持此文件类型");
  if (!(file.size > 0 && file.size <= (video ? maxVideo : maxImage))) throw Error("文件为空或超出大小限制");
  const id = "media-" + (++sequence);
  const url = URL.createObjectURL(file);
  const ticket = Object.freeze({id, url, name:file.name, mime:file.type, size:file.size});
  tickets.set(id, ticket);
  return ticket;
}

export function release(id) {
  const item = tickets.get(id);
  if (!item) return;
  tickets.delete(id);
  URL.revokeObjectURL(item.url);
  for (const [key, request] of images) if (request.source === item.url) {
    request.controller.abort();
    images.delete(key);
  }
  // Revocation covers every view of this file, including a queued autoplay.
  if (waiting?.source === item.url) waiting = null;
  for (const session of videos) if (session.source === item.url) session.dispose();
}

// Install while a specific file-receiving region is active. Never consume ordinary text paste.
export function fileZone(inside, accept, reject) {
  const life = new AbortController();
  const ingest = files => {
    for (const file of files) {
      try { accept(lease(file)); } catch (e) { reject(e.message); }
    }
  };
  const input = document.createElement("input");
  input.type = "file";
  input.multiple = true;
  input.accept = [...imageTypes, ...videoTypes].join(",");
  input.onchange = () => { ingest(input.files); input.value = ""; };
  for (const kind of ["dragover", "drop", "paste"]) {
    window.addEventListener(kind, e => {
      if (e.defaultPrevented) return;
      const data = e.dataTransfer ?? e.clipboardData;
      if (!data?.types.includes("Files")) return;
      if (kind === "paste" ? !inside(-1,-1) : !inside(e.clientX,e.clientY)) return;
      e.preventDefault();
      if (kind !== "dragover") ingest(data.files);
    }, {signal:life.signal});
  }
  return {
    pick: () => input.click(),
    dispose: () => { input.onchange = null; life.abort(); }
  };
}

function localUrl(source, image = false) {
  const url = new URL(source, document.baseURI);
  const page = new URL(document.baseURI);
  if (url.protocol === 'blob:' && [...tickets.values()].some(t => t.url === url.href)) return url.href;
  if (image && /^data:image\/(png|jpeg|webp|gif);base64,/i.test(source) && source.length <= 1024*1024) return source;
  if (url.protocol !== page.protocol || url.host !== page.host || url.username || url.password ||
      !["http:", "https:", "tauri:"].includes(url.protocol)) throw Error("仅允许同源资源和已选择的文件");
  return url.href;
}

function mediaTarget(source, origins, image) {
  const url = new URL(source, document.baseURI);
  const page = new URL(document.baseURI);
  if (url.protocol !== "https:" || (url.protocol === page.protocol && url.host === page.host)) {
    return {url:localUrl(source, image), remote:false};
  }
  if (!/^https:\/\//i.test(source) || url.username || url.password || url.hostname.includes("*") ||
      !Array.isArray(origins) || !origins.includes(url.origin)) {
    throw Error(image ? "未授权的图片来源" : "未授权的视频来源");
  }
  // Fragments do not identify different HTTP responses.
  url.hash = "";
  return {url:url.href, remote:true};
}

async function readBlob(url, signal, max, kinds, remote = false) {
  if (url.startsWith("data:")) {
    const [meta, raw] = url.split(",");
    return new Blob([Uint8Array.from(atob(raw), x => x.charCodeAt(0))], {type:meta.slice(5,-7)});
  }
  const response = await fetch(url, {
    signal, redirect:"error", credentials:"omit", referrerPolicy:"no-referrer", mode:"cors"
  });
  const type = response.headers.get("Content-Type")?.split(";")[0].trim().toLowerCase();
  const typed = kinds.has(type) || (!remote && (!type || type === "application/octet-stream"));
  if (!response.ok || !typed || Number(response.headers.get("Content-Length")) > max) {
    await response.body?.cancel();
    if (!response.ok) throw Error("读取失败 " + response.status);
    throw Error(typed ? "文件过大" : "文件类型错误");
  }
  if (!response.body) throw Error("文件为空");
  const reader = response.body.getReader();
  const chunks = [];
  let bytes = 0;
  for (;;) {
    const {done, value} = await reader.read();
    if (done) break;
    if ((bytes += value.byteLength) > max) {
      await reader.cancel();
      throw Error("文件过大");
    }
    chunks.push(value);
  }
  if (!bytes) throw Error("文件为空");
  return new Blob(chunks, {type});
}

const images = new Map();
// A responsive gallery can ask for several raster sizes for one download.
// Keep compressed source bytes separate from the bounded PNG raster cache.
const downloads = new Map();
function trim(cache, byteLimit, countLimit) {
  let bytes = 0;
  for (const [key, item] of [...cache].reverse()) {
    bytes += item.bytes;
    if (!item.users && (bytes > byteLimit || cache.size > countLimit)) cache.delete(key);
  }
}

function download(url, signal) {
  let item = downloads.get(url);
  if (!item) {
    const controller = new AbortController();
    const timer = setTimeout(() => controller.abort(new DOMException("图片读取超时", "TimeoutError")), 15000);
    item = {users:0, bytes:0, controller};
    item.ready = readBlob(url, controller.signal, maxImage, imageTypes, true)
      .then(blob => {
        controller.signal.throwIfAborted();
        item.bytes = blob.size;
        item.blob = blob;
        return blob;
      }).catch(error => {
        if (downloads.get(url) === item) downloads.delete(url);
        throw error;
      }).finally(() => clearTimeout(timer));
  }
  downloads.delete(url);
  downloads.set(url, item);
  item.users++;
  const release = () => {
    if (!--item.users && !item.bytes) {
      item.controller.abort();
      if (downloads.get(url) === item) downloads.delete(url);
    }
    trim(downloads, maxImage, 12);
  };
  signal.addEventListener("abort", release, {once:true});
  return item.ready.finally(() => {
    if (!signal.aborted) {
      signal.removeEventListener("abort", release);
      release();
    }
  });
}

async function raster(target, width, entry) {
  const signal = entry.controller.signal;
  const blob = await (target.remote ? download(target.url, signal) :
    readBlob(target.url, signal, maxImage, imageTypes));
  signal.throwIfAborted();
  const img = new Image();
  const url = URL.createObjectURL(blob);
  try {
    img.src = url;
    try { await img.decode(); }
    catch (error) {
      // A corrupt response must not trap the retry action in the source cache.
      if (target.remote && downloads.get(target.url)?.blob === blob) downloads.delete(target.url);
      throw error;
    }
    signal.throwIfAborted();
    entry.naturalWidth = img.naturalWidth;
    entry.naturalHeight = img.naturalHeight;
    const scale = Math.min(1, width / img.naturalWidth, 1536 / img.naturalHeight);
    const canvas = document.createElement('canvas');
    canvas.width = Math.max(1, Math.round(img.naturalWidth * scale));
    canvas.height = Math.max(1, Math.round(img.naturalHeight * scale));
    canvas.getContext("2d").drawImage(img, 0, 0, canvas.width, canvas.height);
    return canvas.toDataURL("image/png").split(",")[1];
  } finally { URL.revokeObjectURL(url); }
}

// A cancelled consumer releases its lease, not another user's shared request.
export function acquire(source, pixels, origins = []) {
  let target;
  try {
    target = mediaTarget(source, origins, true);
    if (!Number.isFinite(pixels) || pixels <= 0) throw Error("图片尺寸错误");
  } catch (error) {
    return {ready:Promise.reject(error), naturalWidth:0, naturalHeight:0, dispose() {}};
  }
  const width = Math.min(1536, Math.max(128, Math.ceil(pixels / 128) * 128));
  const key = JSON.stringify([target.url, width]);
  let entry = images.get(key);
  if (!entry) {
    const controller = new AbortController();
    entry = {source:target.url, users:0, bytes:0, controller, naturalWidth:0, naturalHeight:0};
    entry.ready = raster(target, width, entry).then(result => {
      entry.bytes = result.length;
      trim(images, 8 * 1024 * 1024, 24);
      return result;
    }, error => {
      if (images.get(key) === entry) images.delete(key);
      throw error;
    });
  }
  images.delete(key);
  images.set(key, entry);
  entry.users++;
  let done = false;
  return {
    ready:entry.ready,
    get naturalWidth() { return entry.naturalWidth; },
    get naturalHeight() { return entry.naturalHeight; },
    dispose() {
      if (done) return;
      done = true;
      if (--entry.users === 0 && !entry.bytes) {
        entry.controller.abort();
        if (images.get(key) === entry) images.delete(key);
      }
      trim(images, 8 * 1024 * 1024, 24);
    }
  };
}

// A player can be mounted without owning playback. Detached videos intentionally
// have no DOM position or hit target, so isConnected cannot indicate disposal.
const videos = new Set();
let owner = null;
let waiting = null;
let legacy = null;

function relinquish(session) {
  if (owner !== session) return;
  owner = null;
  const next = waiting;
  waiting = null;
  next?.offer();
}

// Preserve the original single replaceable preview slot for four-argument users.
export function decoder(source, frame, status, failure) {
  legacy?.dispose();
  legacy = openVideo(source, frame, status, failure);
  legacy.update(true, true, false, false);
  return legacy;
}

// 480px longest edge at <= 15 samples/s. Audio and seeking use the media clock.
// No I/O until the first intersecting update. One session per mounted control.
export function openVideo(source, frame, status, failure, origins = []) {
  const life = new AbortController();
  const grants = Array.isArray(origins) ? origins.slice() : [];
  const video = document.createElement("video");
  const canvas = document.createElement("canvas");
  const ctx = canvas.getContext("2d");
  let raf, url, lastFrame, last = -1, painted = -1;
  let full = false, intersects = false, autoplay = false, eligible = false, decoded = false;
  let flight, request, timer, failed = false, running = false;
  const active = () => !life.signal.aborted;
  const visible = () => active() && !failed && intersects && !document.hidden;
  const canAutoPlay = () => visible() && full && autoplay && decoded;
  const notify = () => {
    if (active()) status(video.currentTime, video.duration || 0, running, video.muted, video.playbackRate);
  };
  const session = {source, offer, pause, dispose};
  videos.add(session);

  async function load() {
    const controller = flight = new AbortController();
    const timeout = setTimeout(() => controller.abort(), 15000);
    try {
      // A rapid mount/unmount or update(false) must not start a request.
      await Promise.resolve();
      if (flight !== controller || !visible()) return;
      const target = mediaTarget(source, grants, false);
      const blob = await readBlob(target.url, controller.signal, maxVideo, videoTypes, target.remote);
      if (flight !== controller || !visible()) return;
      controller.signal.throwIfAborted();
      video.src = url = URL.createObjectURL(blob);
    } catch (error) {
      if (flight === controller && active()) fail(controller.signal.aborted ? "视频读取超时" : error.message);
    } finally {
      clearTimeout(timeout);
      if (flight === controller) flight = null;
    }
  }

  function cancelLoad() {
    flight?.abort();
    flight = null;
  }
  function cancelOffer() {
    clearTimeout(timer);
    if (waiting === session) waiting = null;
  }
  function pause() {
    cancelOffer();
    request = null;
    cancelAnimationFrame(raf);
    video.pause();
    const changed = running;
    running = false;
    relinquish(session);
    if (changed) notify();
  }
  function fail(message) {
    if (!active() || failed) return;
    failed = true;
    pause();
    failure(message);
  }
  function offer() {
    if (!canAutoPlay() || owner === session) return;
    if (owner) waiting = session; // Only the most recent eligible candidate waits.
    else start(true);
  }
  async function start(automatic) {
    if (!visible() || !url || request || running) return;
    cancelOffer();
    // Claim first. Pausing the old player must not admit a third player.
    const previous = owner;
    owner = session;
    const token = request = {automatic};
    if (previous && previous !== session) previous.pause();
    if (request !== token) return;
    try {
      await video.play();
      if (request === token) request = null;
    } catch (error) {
      // An older play() may reject after pause, retry or a different owner.
      if (request !== token) return;
      pause();
      if (!active() || error.name === "AbortError") return;
      // A blocked automatic start retains its first frame and manual play.
      if (automatic && error.name === "NotAllowedError") notify();
      else failure("播放被拒绝或格式不受支持");
    }
  }
  function refresh() {
    if (!visible()) {
      eligible = false;
      cancelLoad();
      pause();
      return;
    }
    if (!url && !flight) load();
    const next = canAutoPlay();
    // A manual pause stays paused across layout updates and loop changes.
    if (next === eligible) return;
    eligible = next;
    cancelOffer();
    if (eligible) timer = setTimeout(offer, 200);
    else if (request?.automatic) pause();
  }
  function dispose() {
    if (!active()) return;
    life.abort();
    videos.delete(session);
    if (legacy === control) legacy = null;
    cancelLoad();
    pause();
    video.removeAttribute("src");
    video.load();
    if (url) URL.revokeObjectURL(url);
    lastFrame = null;
    canvas.width = canvas.height = 0;
  }
  function paint(now, force) {
    if (!active() || video.readyState < 2 || !video.videoWidth) return;
    if (!force && (now - last < 66 || painted === video.currentTime)) return;
    last = now;
    painted = video.currentTime;
    const scale = Math.min(480 / video.videoWidth, 480 / video.videoHeight, 1);
    const w = Math.max(1, Math.round(video.videoWidth * scale));
    const h = Math.max(1, Math.round(video.videoHeight * scale));
    if (canvas.width !== w || canvas.height !== h) {
      canvas.width = w;
      canvas.height = h;
    }
    ctx.drawImage(video, 0, 0, w, h);
    // The playback clock can tick several times before the next decoded
    // frame. Keep controls current without uploading identical JPEGs to Skia.
    const sample = canvas.toDataURL("image/jpeg", .86);
    if (force || sample !== lastFrame) {
      lastFrame = sample;
      frame(sample.split(",")[1]);
    }
    notify();
  }
  function tick(now) {
    if (!running || !active() || video.paused) return;
    paint(now, false);
    raf = requestAnimationFrame(tick);
  }
  const listen = (node, kind, fn) => node.addEventListener(kind, fn, {signal:life.signal});
  for (const kind of ["loadedmetadata","volumechange","ratechange"]) listen(video,kind,notify);
  listen(video, "loadeddata", () => { decoded = true; paint(performance.now(), true); refresh(); });
  listen(video, "seeked", () => paint(performance.now(), true));
  listen(video, "playing", () => {
    if (!visible() || owner !== session || video.paused) return video.pause();
    running = true;
    cancelAnimationFrame(raf);
    notify();
    tick(performance.now());
  });
  for (const kind of ["pause","ended"]) listen(video,kind, () => {
    if (!video.paused) return; // Late pause from an earlier attempt.
    if (owner === session) pause();
    else notify();
  });
  listen(video, "error", () => fail("无法解码此视频"));
  listen(document, "visibilitychange", refresh);
  listen(window, "pagehide", () => { waiting = null; dispose(); });
  video.muted = true;
  video.playsInline = true;
  video.preload = "auto";
  const control = {
    source,
    get naturalWidth() { return video.videoWidth; },
    get naturalHeight() { return video.videoHeight; },
    update(fullyVisible, inView, auto, loop) {
      if (!active()) return;
      // Pause once on the edge. A subsequent manual play while partially
      // visible survives repeated measurements and changes to loop settings.
      const lostFull = full && !fullyVisible && inView;
      full = fullyVisible;
      intersects = inView;
      autoplay = auto;
      video.loop = loop;
      if (lostFull) pause();
      refresh();
    },
    play() { start(false); },
    pause,
    seek(seconds) { if (active() && video.duration) video.currentTime = Math.max(0,Math.min(seconds,video.duration)); },
    mute(value) { if (active()) video.muted = value; },
    rate(value) { if (active() && value >= .25 && value <= 2) video.playbackRate = value; },
    dispose
  };
  return control;
}

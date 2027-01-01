window.RKMedia = (function () {
  "use strict";

  function toBase64Utf8(str) {
    const bytes = new TextEncoder().encode(String(str || ""));
    let bin = "";
    for (let i = 0; i < bytes.length; i += 8192) {
      bin += String.fromCharCode.apply(null, bytes.subarray(i, i + 8192));
    }
    return btoa(bin);
  }

  function svgToDataUrl(svgStr) {
    return "data:image/svg+xml;base64," + toBase64Utf8(svgStr);
  }

  function androidColorToCss(val) {
    const c = String(val || "").trim();
    if (!c || c === "@null" || c === "none" || c === "transparent") return "none";
    if (/^#[0-9a-fA-F]{8}$/.test(c)) {
      const a = parseInt(c.slice(1, 3), 16) / 255;
      const r = parseInt(c.slice(3, 5), 16);
      const g = parseInt(c.slice(5, 7), 16);
      const b = parseInt(c.slice(7, 9), 16);
      return "rgba(" + r + "," + g + "," + b + "," + a.toFixed(3) + ")";
    }
    if (/^#[0-9a-fA-F]{4}$/.test(c)) {
      const a = parseInt(c[1] + c[1], 16) / 255;
      const r = parseInt(c[2] + c[2], 16);
      const g = parseInt(c[3] + c[3], 16);
      const b = parseInt(c[4] + c[4], 16);
      return "rgba(" + r + "," + g + "," + b + "," + a.toFixed(3) + ")";
    }
    if (/^#[0-9a-fA-F]{3,6}$/.test(c) || /^(rgb|rgba|hsl)\(/i.test(c) || /^[a-z]+$/i.test(c)) return c;
    return "#2D8CFF";
  }

  function getAttr(el, name) {
    return el.getAttribute("android:" + name) || el.getAttribute(name) || "";
  }

  function sanitizeSvg(rawSvg) {
    const src = String(rawSvg || "").trim();
    if (!src || src.indexOf("<svg") === -1) return "";
    const doc = new DOMParser().parseFromString(src, "image/svg+xml");
    if (doc.querySelector("parsererror")) return "";
    const svg = doc.querySelector("svg");
    if (!svg) return "";

    svg.querySelectorAll("script,foreignObject,iframe,object,embed").forEach(function (n) { n.remove(); });
    const all = [svg].concat(Array.from(svg.querySelectorAll("*")));
    all.forEach(function (el) {
      Array.from(el.attributes).forEach(function (attr) {
        const n = attr.name.toLowerCase();
        const v = String(attr.value || "").trim().toLowerCase();
        if (n.indexOf("on") === 0 || v.indexOf("javascript:") === 0) {
          el.removeAttribute(attr.name);
        }
      });
    });

    if (!svg.getAttribute("xmlns")) svg.setAttribute("xmlns", "http://www.w3.org/2000/svg");
    if (!svg.getAttribute("viewBox")) {
      const w = parseFloat(svg.getAttribute("width")) || 24;
      const h = parseFloat(svg.getAttribute("height")) || 24;
      svg.setAttribute("viewBox", "0 0 " + w + " " + h);
    }
    svg.removeAttribute("width");
    svg.removeAttribute("height");
    return new XMLSerializer().serializeToString(svg);
  }

  function vectorXmlToSvg(rawXml) {
    const src = String(rawXml || "").trim();
    if (!src || src.indexOf("<vector") === -1) return "";
    let xml = src;
    if (xml.indexOf("xmlns:android") === -1) {
      xml = xml.replace("<vector", '<vector xmlns:android="http://schemas.android.com/apk/res/android"');
    }
    const doc = new DOMParser().parseFromString(xml, "application/xml");
    if (doc.querySelector("parsererror")) return "";
    const vec = doc.querySelector("vector");
    if (!vec) return "";

    const vw = parseFloat(getAttr(vec, "viewportWidth")) || 24;
    const vh = parseFloat(getAttr(vec, "viewportHeight")) || 24;
    const tint = getAttr(vec, "tint");

    function convertNode(node) {
      const tag = (node.localName || node.nodeName || "").toLowerCase();
      if (tag === "path") {
        const d = getAttr(node, "pathData");
        if (!d) return "";
        const fill = androidColorToCss(getAttr(node, "fillColor") || tint || "none");
        const stroke = androidColorToCss(getAttr(node, "strokeColor") || "none");
        const sw = getAttr(node, "strokeWidth");
        const cap = getAttr(node, "strokeLineCap");
        const join = getAttr(node, "strokeLineJoin");
        const fa = getAttr(node, "fillAlpha");
        const sa = getAttr(node, "strokeAlpha");
        const ft = getAttr(node, "fillType");
        let out = '<path d="' + RKUI.escapeHtml(d) + '" fill="' + RKUI.escapeHtml(fill) + '"';
        if (stroke !== "none") out += ' stroke="' + RKUI.escapeHtml(stroke) + '"';
        if (sw) out += ' stroke-width="' + RKUI.escapeHtml(sw) + '"';
        if (cap) out += ' stroke-linecap="' + RKUI.escapeHtml(cap) + '"';
        if (join) out += ' stroke-linejoin="' + RKUI.escapeHtml(join) + '"';
        if (fa) out += ' fill-opacity="' + RKUI.escapeHtml(fa) + '"';
        if (sa) out += ' stroke-opacity="' + RKUI.escapeHtml(sa) + '"';
        if (ft === "evenOdd") out += ' fill-rule="evenodd"';
        return out + "/>";
      }
      if (tag === "group") {
        const tx = parseFloat(getAttr(node, "translateX")) || 0;
        const ty = parseFloat(getAttr(node, "translateY")) || 0;
        const px = parseFloat(getAttr(node, "pivotX")) || 0;
        const py = parseFloat(getAttr(node, "pivotY")) || 0;
        const rot = parseFloat(getAttr(node, "rotation")) || 0;
        const sx = getAttr(node, "scaleX") ? parseFloat(getAttr(node, "scaleX")) : 1;
        const sy = getAttr(node, "scaleY") ? parseFloat(getAttr(node, "scaleY")) : 1;
        const tf = [];
        if (tx || ty) tf.push("translate(" + tx + " " + ty + ")");
        if (rot) tf.push("rotate(" + rot + " " + px + " " + py + ")");
        if (sx !== 1 || sy !== 1) tf.push("translate(" + px + " " + py + ") scale(" + sx + " " + sy + ") translate(" + (-px) + " " + (-py) + ")");
        const inner = Array.from(node.children || []).map(convertNode).join("");
        return "<g" + (tf.length ? ' transform="' + tf.join(" ") + '"' : "") + ">" + inner + "</g>";
      }
      return "";
    }

    const body = Array.from(vec.children || []).map(convertNode).join("");
    if (!body) return "";
    return '<svg xmlns="http://www.w3.org/2000/svg" viewBox="0 0 ' + vw + " " + vh + '">' + body + "</svg>";
  }

  function compressScreenshot(file) {
    return new Promise(function (resolve, reject) {
      const reader = new FileReader();
      reader.onerror = function () { reject(new Error("Image read failed")); };
      reader.onload = function () {
        const img = new Image();
        img.onerror = function () { reject(new Error("Invalid image file")); };
        img.onload = function () {
          const maxSide = 960;
          let w = img.naturalWidth || img.width;
          let h = img.naturalHeight || img.height;
          if (w > maxSide || h > maxSide) {
            const ratio = Math.min(maxSide / w, maxSide / h);
            w = Math.max(1, Math.round(w * ratio));
            h = Math.max(1, Math.round(h * ratio));
          }
          const canvas = document.createElement("canvas");
          canvas.width = w;
          canvas.height = h;
          const ctx = canvas.getContext("2d");
          ctx.drawImage(img, 0, 0, w, h);

          let dataUrl = canvas.toDataURL("image/webp", 0.78);
          let ext = "webp";
          if (dataUrl.indexOf("data:image/webp") !== 0) {
            dataUrl = canvas.toDataURL("image/jpeg", 0.78);
            ext = "jpg";
          }
          const comma = dataUrl.indexOf(",");
          const base64 = comma >= 0 ? dataUrl.slice(comma + 1) : dataUrl;
          const approxBytes = Math.round(base64.length * 0.75);
          resolve({
            base64: base64,
            ext: ext,
            previewUrl: dataUrl,
            sizeText: RKUI.formatBytes(approxBytes)
          });
        };
        img.src = String(reader.result || "");
      };
      reader.readAsDataURL(file);
    });
  }

  function openIconStudio(opts) {
    const title = (opts && opts.title) || "Icon Studio";
    const onApply = opts && opts.onApply;
    let mode = "crop";
    let cropImg = null;
    let zoom = 1;
    let offX = 0;
    let offY = 0;
    let dragging = false;
    let startX = 0;
    let startY = 0;
    let svgResult = "";
    let vecResult = "";

    const overlay = document.createElement("div");
    overlay.className = "rk-sub-overlay";
    overlay.innerHTML =
      '<div class="modal-card">' +
        '<div class="modal-head">' +
          "<h3>" + RKUI.escapeHtml(title) + "</h3>" +
          '<button type="button" class="icon-btn" id="icCloseBtn">' + RKIcons.get("close") + "</button>" +
        "</div>" +
        '<div class="modal-body form-stack">' +
          '<div class="pill-picker" id="icModeTabs">' +
            '<button type="button" class="pick-chip active" data-m="crop">Image Crop</button>' +
            '<button type="button" class="pick-chip" data-m="svg">SVG Code</button>' +
            '<button type="button" class="pick-chip" data-m="vector">Vector XML</button>' +
          "</div>" +
          '<div id="icPaneCrop" class="form-stack">' +
            '<div class="crop-stage"><canvas id="icCropCanvas" width="220" height="220"></canvas></div>' +
            '<div class="card-actions">' +
              '<input type="file" id="icImgInput" accept="image/*" class="hidden" />' +
              '<button type="button" class="btn btn-secondary btn-grow" id="icPickImgBtn">' + RKIcons.get("image") + "<span>Choose Image</span></button>" +
              '<button type="button" class="btn btn-secondary" id="icResetCropBtn">Reset</button>' +
            "</div>" +
            '<div class="field"><label>Zoom (<span id="icZoomVal">1.0x</span>) • Drag image to adjust</label><input type="range" id="icZoomRange" min="1" max="3.2" step="0.05" value="1" /></div>' +
          "</div>" +
          '<div id="icPaneSvg" class="form-stack hidden">' +
            '<div class="ic-code-preview" id="icSvgPrev">SVG Preview</div>' +
            '<div class="field"><label>Paste SVG Code</label><textarea id="icSvgIn" class="mono-in" placeholder="<svg viewBox=&quot;0 0 512 512&quot;>...</svg>"></textarea></div>' +
          "</div>" +
          '<div id="icPaneVec" class="form-stack hidden">' +
            '<div class="ic-code-preview" id="icVecPrev">Vector Preview</div>' +
            '<div class="field"><label>Paste Android Vector XML</label><textarea id="icVecIn" class="mono-in" placeholder="<vector android:viewportWidth=&quot;24&quot; android:viewportHeight=&quot;24&quot;>...</vector>"></textarea></div>' +
          "</div>" +
          '<button type="button" class="btn btn-primary btn-full" id="icApplyBtn" disabled>Apply Icon</button>' +
        "</div>" +
      "</div>";

    document.body.appendChild(overlay);
    const canvas = overlay.querySelector("#icCropCanvas");
    const ctx = canvas.getContext("2d");
    const applyBtn = overlay.querySelector("#icApplyBtn");

    function close() { overlay.remove(); }
    overlay.querySelector("#icCloseBtn").addEventListener("click", close);
    overlay.addEventListener("click", function (ev) { if (ev.target === overlay) close(); });

    function drawCrop() {
      ctx.clearRect(0, 0, canvas.width, canvas.height);
      if (!cropImg) {
        ctx.fillStyle = "rgba(127,127,127,0.12)";
        ctx.fillRect(0, 0, canvas.width, canvas.height);
        ctx.fillStyle = "#8b9bb4";
        ctx.font = "700 13px system-ui,sans-serif";
        ctx.textAlign = "center";
        ctx.fillText("Choose an image to crop", canvas.width / 2, canvas.height / 2 + 4);
        return;
      }
      const iw = cropImg.naturalWidth || cropImg.width;
      const ih = cropImg.naturalHeight || cropImg.height;
      const baseScale = Math.max(canvas.width / iw, canvas.height / ih);
      const dw = iw * baseScale * zoom;
      const dh = ih * baseScale * zoom;
      const maxX = Math.max(0, (dw - canvas.width) / 2);
      const maxY = Math.max(0, (dh - canvas.height) / 2);
      offX = Math.max(-maxX, Math.min(maxX, offX));
      offY = Math.max(-maxY, Math.min(maxY, offY));
      const x = (canvas.width - dw) / 2 + offX;
      const y = (canvas.height - dh) / 2 + offY;
      ctx.drawImage(cropImg, x, y, dw, dh);
    }

    function updateApplyState() {
      let ready = false;
      if (mode === "crop") ready = Boolean(cropImg);
      else if (mode === "svg") ready = Boolean(svgResult);
      else if (mode === "vector") ready = Boolean(vecResult);
      applyBtn.disabled = !ready;
      applyBtn.classList.toggle("ready-highlight", ready);
    }

    overlay.querySelectorAll("#icModeTabs .pick-chip").forEach(function (b) {
      b.addEventListener("click", function () {
        mode = b.getAttribute("data-m");
        overlay.querySelectorAll("#icModeTabs .pick-chip").forEach(function (c) { c.classList.toggle("active", c === b); });
        overlay.querySelector("#icPaneCrop").classList.toggle("hidden", mode !== "crop");
        overlay.querySelector("#icPaneSvg").classList.toggle("hidden", mode !== "svg");
        overlay.querySelector("#icPaneVec").classList.toggle("hidden", mode !== "vector");
        updateApplyState();
      });
    });

    canvas.addEventListener("pointerdown", function (ev) {
      if (!cropImg) return;
      dragging = true;
      startX = ev.clientX;
      startY = ev.clientY;
      canvas.setPointerCapture(ev.pointerId);
    });
    canvas.addEventListener("pointermove", function (ev) {
      if (!dragging) return;
      offX += ev.clientX - startX;
      offY += ev.clientY - startY;
      startX = ev.clientX;
      startY = ev.clientY;
      drawCrop();
    });
    canvas.addEventListener("pointerup", function () { dragging = false; });
    canvas.addEventListener("pointercancel", function () { dragging = false; });

    overlay.querySelector("#icZoomRange").addEventListener("input", function (ev) {
      zoom = parseFloat(ev.target.value) || 1;
      overlay.querySelector("#icZoomVal").textContent = zoom.toFixed(2) + "x";
      drawCrop();
    });

    overlay.querySelector("#icResetCropBtn").addEventListener("click", function () {
      zoom = 1;
      offX = 0;
      offY = 0;
      overlay.querySelector("#icZoomRange").value = "1";
      overlay.querySelector("#icZoomVal").textContent = "1.0x";
      drawCrop();
    });

    overlay.querySelector("#icPickImgBtn").addEventListener("click", function () { overlay.querySelector("#icImgInput").click(); });
    overlay.querySelector("#icImgInput").addEventListener("change", function (ev) {
      const f = ev.target.files && ev.target.files[0];
      if (!f) return;
      const r = new FileReader();
      r.onload = function () {
        const img = new Image();
        img.onload = function () {
          cropImg = img;
          zoom = 1;
          offX = 0;
          offY = 0;
          overlay.querySelector("#icZoomRange").value = "1";
          overlay.querySelector("#icZoomVal").textContent = "1.0x";
          drawCrop();
          updateApplyState();
        };
        img.src = String(r.result || "");
      };
      r.readAsDataURL(f);
    });

    overlay.querySelector("#icSvgIn").addEventListener("input", function (ev) {
      const clean = sanitizeSvg(ev.target.value);
      svgResult = clean ? svgToDataUrl(clean) : "";
      const prev = overlay.querySelector("#icSvgPrev");
      prev.innerHTML = clean ? clean : "Paste valid &lt;svg&gt; code";
      updateApplyState();
    });

    overlay.querySelector("#icVecIn").addEventListener("input", function (ev) {
      const clean = vectorXmlToSvg(ev.target.value);
      vecResult = clean ? svgToDataUrl(clean) : "";
      const prev = overlay.querySelector("#icVecPrev");
      prev.innerHTML = clean ? clean : "Paste valid Android &lt;vector&gt; XML";
      updateApplyState();
    });

    applyBtn.addEventListener("click", function () {
      let finalData = "";
      if (mode === "crop" && cropImg) {
        const out = document.createElement("canvas");
        out.width = 192;
        out.height = 192;
        const octx = out.getContext("2d");
        octx.drawImage(canvas, 0, 0, 192, 192);
        finalData = out.toDataURL("image/webp", 0.88);
        if (finalData.indexOf("data:image/webp") !== 0) finalData = out.toDataURL("image/png");
      } else if (mode === "svg") {
        finalData = svgResult;
      } else if (mode === "vector") {
        finalData = vecResult;
      }
      if (finalData && typeof onApply === "function") onApply(finalData);
      close();
    });

    drawCrop();
  }

  function openLightbox(urls, startIdx) {
    const list = (urls || []).filter(Boolean);
    if (!list.length) return;
    let idx = Math.max(0, Math.min(list.length - 1, startIdx || 0));

    const ov = document.createElement("div");
    ov.className = "rk-lightbox";
    ov.innerHTML =
      '<div class="lb-top">' +
        '<span id="lbCounter">1 / ' + list.length + "</span>" +
        '<button type="button" class="icon-btn" id="lbClose">' + RKIcons.get("close") + "</button>" +
      "</div>" +
      '<div class="lb-stage"><img id="lbImg" alt="Screenshot" /></div>' +
      (list.length > 1
        ? '<div class="lb-nav"><button type="button" class="btn btn-secondary" id="lbPrev">Prev</button><button type="button" class="btn btn-secondary" id="lbNext">Next</button></div>'
        : "");

    document.body.appendChild(ov);
    function paint() {
      ov.querySelector("#lbImg").src = list[idx];
      ov.querySelector("#lbCounter").textContent = (idx + 1) + " / " + list.length;
    }
    ov.querySelector("#lbClose").addEventListener("click", function () { ov.remove(); });
    ov.addEventListener("click", function (ev) { if (ev.target === ov) ov.remove(); });
    const prev = ov.querySelector("#lbPrev");
    const next = ov.querySelector("#lbNext");
    if (prev) prev.addEventListener("click", function () { idx = (idx - 1 + list.length) % list.length; paint(); });
    if (next) next.addEventListener("click", function () { idx = (idx + 1) % list.length; paint(); });
    paint();
  }

  async function extractApkIcon(file) {
    try {
      if (!file || !/\.apk$/i.test(file.name || "") || file.size < 64) return "";
      const tailLen = Math.min(file.size, 65557);
      const tailBuf = await file.slice(file.size - tailLen).arrayBuffer();
      const tv = new DataView(tailBuf);
      let eocd = -1;
      for (let i = tailBuf.byteLength - 22; i >= 0; i--) {
        if (tv.getUint32(i, true) === 0x06054b50) { eocd = i; break; }
      }
      if (eocd < 0) return "";
      const cdSize = tv.getUint32(eocd + 12, true);
      const cdOff = tv.getUint32(eocd + 16, true);
      if (!cdSize || cdOff + cdSize > file.size) return "";

      const cdBuf = await file.slice(cdOff, cdOff + cdSize).arrayBuffer();
      const cv = new DataView(cdBuf);
      const dec = new TextDecoder("utf-8");
      let best = null;
      let p = 0;

      while (p + 46 <= cdBuf.byteLength) {
        if (cv.getUint32(p, true) !== 0x02014b50) break;
        const method = cv.getUint16(p + 10, true);
        const compSize = cv.getUint32(p + 20, true);
        const uncompSize = cv.getUint32(p + 24, true);
        const nLen = cv.getUint16(p + 28, true);
        const eLen = cv.getUint16(p + 30, true);
        const cLen = cv.getUint16(p + 32, true);
        const locOff = cv.getUint32(p + 42, true);
        const name = dec.decode(new Uint8Array(cdBuf, p + 46, nLen));
        p += 46 + nLen + eLen + cLen;

        if ((method !== 0 && method !== 8) || compSize < 120 || compSize > 4 * 1024 * 1024) continue;
        if (!/\.(png|webp)$/i.test(name)) continue;
        if (/background|monochrome|notify|notification|stat_/i.test(name)) continue;

        let score = 0;
        if (/ic_launcher(_round)?\.(png|webp)$/i.test(name)) score += 120;
        else if (/ic_launcher/i.test(name)) score += 90;
        else if (/(app_icon|launcher|logo|icon)\.(png|webp)$/i.test(name)) score += 55;
        if (/mipmap/i.test(name)) score += 30;
        else if (/drawable/i.test(name)) score += 10;
        if (/xxxhdpi/i.test(name)) score += 40;
        else if (/xxhdpi/i.test(name)) score += 35;
        else if (/xhdpi/i.test(name)) score += 25;
        else if (/hdpi/i.test(name)) score += 15;
        if (/foreground/i.test(name)) score -= 25;
        score += Math.min(20, Math.floor(uncompSize / 2048));

        if (score >= 70 && (!best || score > best.score)) {
          best = { name: name, method: method, compSize: compSize, locOff: locOff, score: score };
        }
      }
      if (!best) return "";

      const lhBuf = await file.slice(best.locOff, best.locOff + 30).arrayBuffer();
      const lv = new DataView(lhBuf);
      if (lv.getUint32(0, true) !== 0x04034b50) return "";
      const dataOff = best.locOff + 30 + lv.getUint16(26, true) + lv.getUint16(28, true);
      const compBuf = await file.slice(dataOff, dataOff + best.compSize).arrayBuffer();

      let rawBuf = compBuf;
      if (best.method === 8) {
        if (typeof DecompressionStream === "undefined") return "";
        const ds = new DecompressionStream("deflate-raw");
        rawBuf = await new Response(new Blob([compBuf]).stream().pipeThrough(ds)).arrayBuffer();
      }
      const mime = /\.webp$/i.test(best.name) ? "image/webp" : "image/png";
      const objUrl = URL.createObjectURL(new Blob([rawBuf], { type: mime }));
      return await new Promise(function (resolve) {
        const img = new Image();
        img.onload = function () {
          const canvas = document.createElement("canvas");
          canvas.width = 192;
          canvas.height = 192;
          canvas.getContext("2d").drawImage(img, 0, 0, 192, 192);
          URL.revokeObjectURL(objUrl);
          let out = canvas.toDataURL("image/webp", 0.9);
          if (out.indexOf("data:image/webp") !== 0) out = canvas.toDataURL("image/png");
          resolve(out);
        };
        img.onerror = function () { URL.revokeObjectURL(objUrl); resolve(""); };
        img.src = objUrl;
      });
    } catch (e) {
      return "";
    }
  }

  return {
    sanitizeSvg: sanitizeSvg,
    vectorXmlToSvg: vectorXmlToSvg,
    svgToDataUrl: svgToDataUrl,
    compressScreenshot: compressScreenshot,
    extractApkIcon: extractApkIcon,
    openIconStudio: openIconStudio,
    openLightbox: openLightbox
  };
})();
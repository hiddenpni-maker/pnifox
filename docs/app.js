(() => {
  const REPO = "hiddenpni-maker/pnifox";
  const FALLBACK_TAG = "v3.3.5";

  // 1. Living animated cyber-network constellation canvas
  function initNetworkCanvas() {
    const canvas = document.getElementById("bg-network");
    if (!canvas) return;
    const ctx = canvas.getContext("2d");
    let w = (canvas.width = window.innerWidth);
    let h = (canvas.height = window.innerHeight);
    const count = Math.min(54, Math.max(24, Math.floor((w * h) / 26000)));
    const mouse = { x: -9999, y: -9999 };
    const nodes = Array.from({ length: count }, (_, i) => ({
      x: Math.random() * w,
      y: Math.random() * h,
      vx: (Math.random() - 0.5) * 0.42,
      vy: (Math.random() - 0.5) * 0.42,
      r: 1.5 + Math.random() * 1.8,
      color: i % 3 === 0 ? "16, 185, 129" : "255, 106, 26",
    }));

    window.addEventListener("resize", () => {
      w = canvas.width = window.innerWidth;
      h = canvas.height = window.innerHeight;
    });
    window.addEventListener("mousemove", (e) => {
      mouse.x = e.clientX;
      mouse.y = e.clientY;
    }, { passive: true });

    function tick() {
      ctx.clearRect(0, 0, w, h);
      for (let i = 0; i < nodes.length; i++) {
        const a = nodes[i];
        a.x += a.vx;
        a.y += a.vy;
        if (a.x < 0 || a.x > w) a.vx *= -1;
        if (a.y < 0 || a.y > h) a.vy *= -1;

        // Subtle attraction toward cursor
        const mdx = mouse.x - a.x;
        const mdy = mouse.y - a.y;
        const mdist = Math.hypot(mdx, mdy);
        if (mdist < 180 && mdist > 1) {
          ctx.beginPath();
          ctx.strokeStyle = `rgba(${a.color}, ${(1 - mdist / 180) * 0.28})`;
          ctx.lineWidth = 1;
          ctx.moveTo(a.x, a.y);
          ctx.lineTo(mouse.x, mouse.y);
          ctx.stroke();
        }

        for (let j = i + 1; j < nodes.length; j++) {
          const b = nodes[j];
          const d = Math.hypot(a.x - b.x, a.y - b.y);
          if (d < 155) {
            ctx.beginPath();
            ctx.strokeStyle = `rgba(${a.color}, ${(1 - d / 155) * 0.18})`;
            ctx.lineWidth = 0.9;
            ctx.moveTo(a.x, a.y);
            ctx.lineTo(b.x, b.y);
            ctx.stroke();
          }
        }

        ctx.beginPath();
        ctx.fillStyle = `rgba(${a.color}, 0.78)`;
        ctx.arc(a.x, a.y, a.r, 0, Math.PI * 2);
        ctx.fill();
      }
      requestAnimationFrame(tick);
    }
    requestAnimationFrame(tick);
  }
  initNetworkCanvas();

  // 2. Cursor-tracking spotlight on cards
  document.querySelectorAll(".spotlight-card").forEach((card) => {
    card.addEventListener("mousemove", (e) => {
      const rect = card.getBoundingClientRect();
      card.style.setProperty("--mx", `${e.clientX - rect.left}px`);
      card.style.setProperty("--my", `${e.clientY - rect.top}px`);
    });
  });

  // 3. Scroll-reveal animations
  const revealEls = document.querySelectorAll(".reveal");
  if ("IntersectionObserver" in window && revealEls.length) {
    const io = new IntersectionObserver((entries) => {
      entries.forEach((en) => {
        if (en.isIntersecting) {
          en.target.classList.add("visible");
          io.unobserve(en.target);
        }
      });
    }, { threshold: 0.12 });
    revealEls.forEach((el) => io.observe(el));
  } else {
    revealEls.forEach((el) => el.classList.add("visible"));
  }

  // 4. Interactive Showcase Carousel
  const slidesData = [
    {
      img: "assets/showcase-nexus.jpg",
      tag: "8 CORES • ONE UNIFIED APP",
      titleFa: "۸ موتور تخصصی، بدون شلوغی و نصب چند برنامه",
      titleEn: "8 Specialized Engines Inside One Unified App",
      descFa: "به‌جای نصب اپلیکیشن‌های پراکنده برای هر پروتکل، pnifox هسته‌های AETHER، Xray، Sing-box، Tor، Psiphon، MHR، Firefox VPN و DNSTT را یک‌جا مدیریت می‌کند.",
      descEn: "Instead of installing separate apps for every protocol, pnifox orchestrates AETHER, Xray, Sing-box, Tor, Psiphon, MHR, Firefox VPN, and DNSTT in one interface.",
      bulletsFa: [
        "اتصال یک‌کلیکی با انتخاب خودکار بهترین مسیر",
        "بایپس هوشمند سایت‌های ایرانی و بانکی بدون قطع VPN",
        "آپدیت خودکار قابل ادامه (Resumable) روی هر ۳ سیستم‌عامل",
      ],
      bulletsEn: [
        "One-tap connect with automatic best-path selection",
        "Smart domestic & banking bypass without dropping VPN",
        "Resumable HTTP Range auto-updates on Android, Windows & Linux",
      ],
    },
    {
      img: "assets/showcase-gaming.jpg",
      tag: "GAMING • REAL TLS PING • H3→H2",
      titleFa: "بهینه‌ساز واقعی گیمینگ با پینگ دقیق و ضدتحریم",
      titleEn: "True Gaming Optimizer with Real TLS Latency",
      descFa: "مجهز به ضدDPI محلی روی SNI، حالت DNS ضدتحریم روی WinTUN/Linux TUN و WARP گیمینگ با سوییچ خودکار HTTP/3 به HTTP/2 هنگام اختلال UDP.",
      descEn: "Features local TCP SNI DPI Desync, Anti-Sanction DNS over TUN, and Gaming WARP with automatic 15s HTTP/3 to HTTP/2 failover when UDP is throttled.",
      bulletsFa: [
        "سنجش واقعی زمان TLS Handshake به‌جای پینگ فیک 1ms",
        "سازگار با بازی‌های آنلاین PC، کنسول (Hotspot) و موبایل",
        "اسکنر DNS پورت ۵۳ با تشخیص مسموم‌سازی ISP",
      ],
      bulletsEn: [
        "Measures real end-to-end TLS handshake latency over TUN",
        "Works for PC games, consoles via Hotspot sharing, and mobile",
        "Port-53 DNS scanner with ISP poisoning detection",
      ],
    },
    {
      img: "assets/hero-cyberfox.jpg",
      tag: "ANDROID • WINDOWS • LINUX x64",
      titleFa: "تجربه یکپارچه روی اندروید، ویندوز و لینوکس",
      titleEn: "Native Cross-Platform Experience Everywhere",
      descFa: "از گوشی اندرویدی تا دسکتاپ ویندوز (Setup + WinTUN) و لینوکس (.deb + Linux TUN) با رابط کاربری یکسان و انتقال سریع کانفیگ با QR کد.",
      descEn: "Identical workflow across Android APK, Windows Setup (WinTUN), and Linux x64 (.deb + Linux TUN) with instant QR cross-device backup.",
      bulletsFa: [
        "بسته رسمی .deb و پرتابل .tar.gz برای توزیع‌های لینوکس",
        "اسپیدتست واقعی چنداستریمه داخل تونل فعال",
        "کدکاملاً متن‌باز (GPL-3.0) با بیلد شفاف در GitHub Actions",
      ],
      bulletsEn: [
        "Official .deb package & portable .tar.gz for Linux distros",
        "Real multi-stream speedtest inside the active tunnel",
        "100% Open-Source GPL-3.0 built transparently on GitHub Actions",
      ],
    },
  ];

  let currentSlide = 0;
  let slideTimer = null;

  function renderSlide(idx) {
    const shell = document.getElementById("showcase-shell");
    if (!shell) return;
    currentSlide = (idx + slidesData.length) % slidesData.length;
    const s = slidesData[currentSlide];
    const isEn = document.documentElement.lang === "en";

    shell.querySelectorAll(".showcase-slide-img").forEach((img, i) => {
      img.classList.toggle("active", i === currentSlide);
    });
    shell.querySelectorAll(".sc-pill").forEach((p, i) => {
      p.classList.toggle("active", i === currentSlide);
    });
    const tagEl = document.getElementById("sc-tag");
    const titleEl = document.getElementById("sc-title");
    const descEl = document.getElementById("sc-desc");
    const bulletsEl = document.getElementById("sc-bullets");
    if (tagEl) tagEl.textContent = s.tag;
    if (titleEl) titleEl.textContent = isEn ? s.titleEn : s.titleFa;
    if (descEl) descEl.textContent = isEn ? s.descEn : s.descFa;
    if (bulletsEl) {
      const items = isEn ? s.bulletsEn : s.bulletsFa;
      bulletsEl.innerHTML = items.map((t) => `<li>${t}</li>`).join("");
    }
  }

  function initShowcase() {
    const shell = document.getElementById("showcase-shell");
    if (!shell) return;
    shell.querySelectorAll(".sc-pill").forEach((p, i) => {
      p.addEventListener("click", () => {
        renderSlide(i);
        resetSlideTimer();
      });
    });
    const prev = document.getElementById("sc-prev");
    const next = document.getElementById("sc-next");
    if (prev) prev.addEventListener("click", () => { renderSlide(currentSlide - 1); resetSlideTimer(); });
    if (next) next.addEventListener("click", () => { renderSlide(currentSlide + 1); resetSlideTimer(); });
    shell.addEventListener("mouseenter", () => clearInterval(slideTimer));
    shell.addEventListener("mouseleave", resetSlideTimer);
    renderSlide(0);
    resetSlideTimer();
  }

  function resetSlideTimer() {
    clearInterval(slideTimer);
    slideTimer = setInterval(() => renderSlide(currentSlide + 1), 6500);
  }

  // 5. Toast & Copy helper
  function showToast(msg) {
    let el = document.getElementById("pnifox-toast");
    if (!el) {
      el = document.createElement("div");
      el.id = "pnifox-toast";
      el.className = "toast";
      document.body.appendChild(el);
    }
    el.textContent = msg;
    el.classList.add("show");
    clearTimeout(el._t);
    el._t = setTimeout(() => el.classList.remove("show"), 2200);
  }

  document.addEventListener("click", (e) => {
    const btn = e.target.closest("[data-copy]");
    if (!btn) return;
    const text = btn.getAttribute("data-copy");
    if (!text) return;
    navigator.clipboard.writeText(text).then(() => {
      const isEn = document.documentElement.lang === "en";
      showToast(isEn ? "Copied to clipboard ✓" : "با موفقیت کپی شد ✓");
      const orig = btn.textContent;
      btn.textContent = isEn ? "Copied ✓" : "کپی شد ✓";
      setTimeout(() => { btn.textContent = orig; }, 1600);
    }).catch(() => showToast("Copy failed"));
  });

  // 6. Tabs & FAQ
  document.querySelectorAll("[data-tab-group]").forEach((group) => {
    const groupName = group.getAttribute("data-tab-group");
    const buttons = group.querySelectorAll("[data-tab]");
    buttons.forEach((btn) => {
      btn.addEventListener("click", () => {
        const target = btn.getAttribute("data-tab");
        buttons.forEach((b) => b.classList.toggle("active", b === btn));
        document.querySelectorAll(`[data-panel-group="${groupName}"]`).forEach((p) => {
          p.classList.toggle("active", p.getAttribute("data-panel") === target);
        });
      });
    });
  });

  document.querySelectorAll(".faq-q").forEach((btn) => {
    btn.addEventListener("click", () => btn.closest(".faq-item").classList.toggle("open"));
  });

  // 7. Language Toggle (FA <-> EN)
  function applyLang(lang) {
    document.documentElement.lang = lang;
    document.documentElement.dir = lang === "en" ? "ltr" : "rtl";
    document.querySelectorAll("[data-fa][data-en]").forEach((el) => {
      el.textContent = lang === "en" ? el.getAttribute("data-en") : el.getAttribute("data-fa");
    });
    const toggle = document.getElementById("lang-toggle");
    if (toggle) toggle.textContent = lang === "en" ? "فارسی" : "EN";
    try { localStorage.setItem("pnifox_lang", lang); } catch (_) {}
    renderSlide(currentSlide);
  }

  const savedLang = (() => { try { return localStorage.getItem("pnifox_lang"); } catch (_) { return null; } })();
  if (savedLang === "en" || savedLang === "fa") applyLang(savedLang);
  const langToggle = document.getElementById("lang-toggle");
  if (langToggle) {
    langToggle.addEventListener("click", () => applyLang(document.documentElement.lang === "en" ? "fa" : "en"));
  }

  // 8. Auto-fetch latest GitHub Release
  function formatMB(bytes) {
    if (!bytes || bytes <= 0) return "";
    return `${(bytes / (1024 * 1024)).toFixed(1)} MB`;
  }

  async function hydrateLatestRelease() {
    const baseDl = (tag, file) => `https://github.com/${REPO}/releases/download/${tag}/${file}`;
    try {
      const res = await fetch(`https://api.github.com/repos/${REPO}/releases/latest`, {
        headers: { Accept: "application/vnd.github+json" },
      });
      if (!res.ok) throw new Error("status " + res.status);
      const data = await res.json();
      const tag = data.tag_name || FALLBACK_TAG;
      document.querySelectorAll("[data-latest-version]").forEach((el) => { el.textContent = tag; });
      const assets = Array.isArray(data.assets) ? data.assets : [];
      const findAsset = (key) => {
        const exact = assets.find((a) => a.name === key);
        if (exact) return exact;
        const suffix = key.replace(/^pnifox-(?:v[0-9.]+-)?/, "");
        const bySuffix = assets.find((a) => a.name.endsWith(suffix));
        if (bySuffix) return bySuffix;
        if (key.includes("windows") && key.endsWith(".exe")) return assets.find((a) => a.name.endsWith(".exe"));
        if (key.includes("windows") && key.endsWith(".zip")) return assets.find((a) => a.name.includes("windows") && a.name.endsWith(".zip"));
        if (key.includes("linux") && key.endsWith(".deb")) return assets.find((a) => a.name.endsWith(".deb"));
        if (key.includes("linux") && key.endsWith(".tar.gz")) return assets.find((a) => a.name.includes("linux") && a.name.endsWith(".tar.gz"));
        return null;
      };

      document.querySelectorAll("[data-asset]").forEach((el) => {
        const assetKey = el.getAttribute("data-asset");
        const matched = findAsset(assetKey);
        if (matched && matched.browser_download_url) {
          el.href = matched.browser_download_url;
          const sizeEl = document.querySelector(`[data-asset-size="${assetKey}"]`);
          if (sizeEl) sizeEl.textContent = formatMB(matched.size);
          const nameEl = document.querySelector(`[data-asset-name="${assetKey}"]`);
          if (nameEl) nameEl.textContent = matched.name;
        } else {
          const fallbackFile = assetKey.startsWith("SHA256") ? assetKey : assetKey.replace(/^pnifox-(?:v[0-9.]+-)?/, `pnifox-${tag}-`);
          el.href = baseDl(tag, fallbackFile);
        }
      });

      const linuxDeb = findAsset("pnifox-linux-x64.deb");
      const debFile = (linuxDeb && linuxDeb.name) ? linuxDeb.name : `pnifox-${tag}-linux-x64.deb`;
      const linuxCmd = document.getElementById("linux-install-cmd");
      if (linuxCmd) {
        const cmdText = `curl -fL "https://github.com/${REPO}/releases/download/${tag}/${debFile}" -o ${debFile}\nsudo apt update && sudo apt install -y ./${debFile}`;
        linuxCmd.textContent = cmdText;
        const copyBtn = document.getElementById("linux-install-copy");
        if (copyBtn) copyBtn.setAttribute("data-copy", cmdText);
      }
    } catch (_) {
      document.querySelectorAll("[data-latest-version]").forEach((el) => { el.textContent = FALLBACK_TAG; });
      document.querySelectorAll("[data-asset]").forEach((el) => {
        const key = el.getAttribute("data-asset");
        const fallbackFile = key.startsWith("SHA256") ? key : key.replace(/^pnifox-(?:v[0-9.]+-)?/, `pnifox-${FALLBACK_TAG}-`);
        el.href = baseDl(FALLBACK_TAG, fallbackFile);
      });
    }
  }

  // 9. QR Code Renderer for donate.html
  function renderDonationQrs() {
    const containers = document.querySelectorAll("[data-qr]");
    if (!containers.length) return;
    containers.forEach((box) => {
      const value = box.getAttribute("data-qr");
      if (!value) return;
      if (typeof window.qrcode === "function") {
        try {
          const qr = window.qrcode(0, "M");
          qr.addData(value);
          qr.make();
          box.innerHTML = qr.createSvgTag({ scalable: true, margin: 2 });
          return;
        } catch (_) {}
      }
      const img = document.createElement("img");
      img.alt = "QR Code";
      img.loading = "lazy";
      img.src = `https://api.qrserver.com/v1/create-qr-code/?size=200x200&margin=6&data=${encodeURIComponent(value)}`;
      box.innerHTML = "";
      box.appendChild(img);
    });
  }

  async function hydrateSiblingProjects() {
    const repos = ["hiddenpni-maker/fox-planner", "hiddenpni-maker/bebineem-app"];
    for (const r of repos) {
      try {
        const [metaRes, relRes] = await Promise.all([
          fetch(`https://api.github.com/repos/${r}`, { headers: { Accept: "application/vnd.github+json" } }),
          fetch(`https://api.github.com/repos/${r}/releases/latest`, { headers: { Accept: "application/vnd.github+json" } }),
        ]);
        if (metaRes.ok) {
          const meta = await metaRes.json();
          const descEl = document.querySelector(`[data-repo-desc="${r}"]`);
          if (descEl && meta.description) {
            descEl.setAttribute("data-en", meta.description);
            if (document.documentElement.lang === "en") descEl.textContent = meta.description;
          }
        }
        if (relRes.ok) {
          const rel = await relRes.json();
          const verEl = document.querySelector(`[data-repo-ver="${r}"]`);
          if (verEl && rel.tag_name) verEl.textContent = rel.tag_name;
        }
      } catch (_) {}
    }
  }


  // Project card sub-tabs (Fox Planner & Bebineem)
  document.querySelectorAll("[data-ptab-group]").forEach((group) => {
    const g = group.getAttribute("data-ptab-group");
    const btns = group.querySelectorAll("[data-ptab]");
    btns.forEach((btn) => {
      btn.addEventListener("click", () => {
        const target = btn.getAttribute("data-ptab");
        btns.forEach((b) => b.classList.toggle("active", b === btn));
        document.querySelectorAll(`[data-ppane-group="${g}"]`).forEach((p) => {
          p.classList.toggle("active", p.getAttribute("data-ppane") === target);
        });
      });
    });
  });

  
  // 10. Mobile hamburger drawer & Home preview step pulse
  const menuBtn = document.querySelector("[data-menu-toggle]");
  const mobileDrawer = document.querySelector("[data-mobile-drawer]");
  if (menuBtn && mobileDrawer) {
    menuBtn.addEventListener("click", () => {
      const open = mobileDrawer.classList.toggle("open");
      menuBtn.setAttribute("aria-expanded", open ? "true" : "false");
    });
    mobileDrawer.querySelectorAll("a").forEach((link) => {
      link.addEventListener("click", () => {
        mobileDrawer.classList.remove("open");
        menuBtn.setAttribute("aria-expanded", "false");
      });
    });
  }

  const homeFlowNodes = document.querySelectorAll(".home-flow-node");
  if (homeFlowNodes.length) {
    let hfIdx = 0;
    setInterval(() => {
      hfIdx = (hfIdx + 1) % homeFlowNodes.length;
      homeFlowNodes.forEach((n, i) => n.classList.toggle("lit", i === hfIdx));
    }, 2200);
  }

  initShowcase();
  hydrateLatestRelease();
  hydrateSiblingProjects();
  if (document.readyState === "loading") {
    document.addEventListener("DOMContentLoaded", renderDonationQrs);
  } else {
    renderDonationQrs();
  }
})();

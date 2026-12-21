const MODULES = {
  terminal: {
    img: 'assets/showcase-terminal.png',
    alt: 'Armacy terminal running zsh on Ubuntu arm64 with Omarchy Waybar',
    badge: 'Terminal',
    title: 'Full Ubuntu proot shell with Omarchy Waybar',
    desc: 'Run standard Linux CLI tools, zsh, Node.js, Python, and Git inside an isolated arm64 sandbox without root. Custom wallpapers, opacity, and Termux extra-keys stay responsive across portrait and desktop modes.',
    points: [
      'Multi-session tabs with persistent processes',
      'Hardware keyboard shortcuts & mouse support',
      'Dynamic border radius & translucency from theme configs',
    ],
  },
  themes: {
    img: 'assets/showcase-themes.png',
    alt: 'Omarchy Style theme and wallpaper switcher in Armacy',
    badge: 'Omarchy // Style',
    title: 'Install any Omarchy theme from GitHub',
    desc: 'Browse the built-in Omarchy Store or paste any repository URL. Armacy parses colors.toml, alacritty.toml, kitty.conf, ghostty.conf, hyprland.conf rounding, and bundled wallpapers automatically.',
    points: [
      'One-tap theme & wallpaper quick switcher',
      'Supports device gallery wallpapers & blur tuning',
      'Writes ~/.config/omarchy/current/ symlinks for Linux CLI',
    ],
  },
  home: {
    img: 'assets/showcase-home.png',
    alt: 'Armacy home workspace with projects and GitHub Trending widget',
    badge: 'Workspace Home',
    title: 'Projects, quick launchers & live OWL widgets',
    desc: 'Manage local codebases, launch Linux GUI apps, and pin interactive desktop widgets like GitHub Trending directly on your workspace home.',
    points: [
      'Auto-detects Android & Linux project roots',
      'OmaLauncher-inspired OWL widget runtime',
      'Fast switching across 8 workspace modes',
    ],
  },
  clock: {
    img: 'assets/showcase-clock.png',
    alt: 'Armacy Waybar clock popup with calendar and notification center',
    badge: 'Clock & Notify',
    title: 'Waybar clock, calendar & Linux notifications',
    desc: 'Tap the Waybar clock to open the Omarchy-style calendar and two-tab notification center. Linux notify-send calls are bridged straight into Armacy via UrlBridge.',
    points: [
      'Live Gradle build status & process alerts',
      'Full Linux notify-send support from proot',
      'Interactive month navigation calendar',
    ],
  },
  files: {
    img: 'assets/showcase-files.png',
    alt: 'Armacy File Explorer with quick path chips',
    badge: 'File Explorer',
    title: 'Navigate Android & Linux paths in one tap',
    desc: 'Jump between sdcard, project roots, Linux /, and ~/.config with quick chips. Launch Node or HTTP servers, compress folders to ZIP, or open any file in the editor or terminal.',
    points: [
      'One-tap cd here and folder ZIP backups',
      'Built-in Node :3000 & HTTP :8080 quick servers',
      'Context actions for Python, Bash, and HTML preview',
    ],
  },
  apps: {
    img: 'assets/showcase-apps.png',
    alt: 'Armacy Apps launcher, Widgets Store, and Terminal Store',
    badge: 'Apps & Stores',
    title: 'Launch TUI tools, widgets & Linux packages',
    desc: 'Pin CLI/TUI utilities like ollama or omagit, browse community widgets in the Widgets Store, or search and install Ubuntu packages directly from the Terminal Store.',
    points: [
      'Custom TUI & X11/GUI app shortcuts',
      'Built-in apt package search & installer',
      'Downloadable OWL desktop widgets',
    ],
  },
  build: {
    img: 'assets/showcase-build.png',
    alt: 'Armacy Android Gradle Build Studio',
    badge: 'Build Studio',
    title: 'Build, sign & inspect Android apps on device',
    desc: 'Create new Android projects from templates, run Debug/Release/AAB builds, inspect Gradle storage usage, and stream real-time compilation logs with one tap.',
    points: [
      'Create, backup (ZIP), and restore Android projects',
      'Automatic Gradle cache budget & cleaner',
      'Instant APK install & AI error diagnostics',
    ],
  },
};

const tabs = document.querySelectorAll('.tab-btn');
const imgEl = document.getElementById('showcase-img');
const badgeEl = document.getElementById('showcase-badge');
const titleEl = document.getElementById('showcase-title');
const descEl = document.getElementById('showcase-desc');
const pointsEl = document.getElementById('showcase-points');

tabs.forEach((btn) => {
  btn.addEventListener('click', () => {
    const key = btn.dataset.key;
    const data = MODULES[key];
    if (!data) return;

    tabs.forEach((b) => {
      b.classList.remove('is-active');
      b.setAttribute('aria-selected', 'false');
    });
    btn.classList.add('is-active');
    btn.setAttribute('aria-selected', 'true');

    imgEl.src = data.img;
    imgEl.alt = data.alt;
    badgeEl.textContent = data.badge;
    titleEl.textContent = data.title;
    descEl.textContent = data.desc;
    pointsEl.innerHTML = data.points.map((p) => `<li>${p}</li>`).join('');
  });
});

const lightbox = document.getElementById('lightbox');
const lightboxImg = document.getElementById('lightbox-img');
const lightboxCaption = document.getElementById('lightbox-caption');
const lightboxClose = document.getElementById('lightbox-close');

document.querySelectorAll('.gallery-item').forEach((item) => {
  item.addEventListener('click', () => {
    lightboxImg.src = item.dataset.full;
    lightboxImg.alt = item.querySelector('img').alt;
    lightboxCaption.textContent = item.dataset.caption;
    lightbox.hidden = false;
  });
});

function closeLightbox() {
  lightbox.hidden = true;
  lightboxImg.src = '';
}

lightboxClose.addEventListener('click', closeLightbox);
lightbox.addEventListener('click', (e) => {
  if (e.target === lightbox) closeLightbox();
});
document.addEventListener('keydown', (e) => {
  if (e.key === 'Escape' && !lightbox.hidden) closeLightbox();
});

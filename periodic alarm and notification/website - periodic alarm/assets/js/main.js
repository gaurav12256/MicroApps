/* ═══════════════════════════════════════════════════════════════════
   Periodic Alarm — site behaviour
   No dependencies. Everything degrades to a usable page if this file
   fails to load: the nav is a plain list, links still jump, and the
   header is still readable.
   ═══════════════════════════════════════════════════════════════════ */
(() => {
  'use strict';

  const header = document.getElementById('site-header');
  const toggle = document.getElementById('nav-toggle');
  const nav = document.getElementById('primary-nav');
  const scrim = document.getElementById('nav-scrim');

  const reduceMotion = window.matchMedia('(prefers-reduced-motion: reduce)');
  const isMobileNav = () => window.matchMedia('(max-width: 760px)').matches;

  /* ── Mobile navigation sheet ─────────────────────────────────── */

  let lastFocused = null;

  // `getClientRects()` is the reliable "is this rendered" test. `offsetParent`
  // is not: it returns null for anything inside a position: fixed subtree,
  // which is exactly what the open sheet is.
  const focusables = () =>
    Array.from(nav.querySelectorAll('a[href], button:not([disabled])')).filter(
      (el) => el.getClientRects().length > 0
    );

  function openNav() {
    const active = document.activeElement;
    lastFocused = active && active !== document.body ? active : toggle;
    nav.classList.add('is-open');
    toggle.setAttribute('aria-expanded', 'true');
    document.documentElement.classList.add('nav-open');
    if (scrim) scrim.hidden = false;
    // Move focus into the sheet so keyboard and screen-reader users land there.
    // `focusables()` reads getClientRects(), which flushes style and layout —
    // by then the sheet is already `visibility: visible` (the CSS steps that
    // property with no duration on open), so focus() is not a no-op.
    const first = focusables()[0];
    if (first) first.focus({ preventScroll: true });
  }

  function closeNav({ restoreFocus = true } = {}) {
    if (!nav.classList.contains('is-open')) return;
    nav.classList.remove('is-open');
    toggle.setAttribute('aria-expanded', 'false');
    document.documentElement.classList.remove('nav-open');
    if (scrim) scrim.hidden = true;
    if (restoreFocus) {
      const target =
        lastFocused && document.contains(lastFocused) ? lastFocused : toggle;
      target.focus({ preventScroll: true });
    }
    lastFocused = null;
  }

  if (toggle && nav) {
    toggle.addEventListener('click', () => {
      nav.classList.contains('is-open') ? closeNav() : openNav();
    });

    // Tapping a destination should close the sheet before the scroll starts.
    nav.addEventListener('click', (e) => {
      if (e.target.closest('a')) closeNav({ restoreFocus: false });
    });

    if (scrim) scrim.addEventListener('click', () => closeNav());

    document.addEventListener('keydown', (e) => {
      if (!nav.classList.contains('is-open')) return;

      if (e.key === 'Escape') {
        e.preventDefault();
        closeNav();
        return;
      }

      // Keep Tab inside the open sheet.
      if (e.key === 'Tab') {
        const items = focusables();
        if (!items.length) return;
        const first = items[0];
        const last = items[items.length - 1];
        if (e.shiftKey && document.activeElement === first) {
          e.preventDefault();
          last.focus();
        } else if (!e.shiftKey && document.activeElement === last) {
          e.preventDefault();
          first.focus();
        }
      }
    });

    // Resizing past the breakpoint must not leave a hidden sheet holding focus.
    window.addEventListener('resize', () => {
      if (!isMobileNav()) closeNav({ restoreFocus: false });
    });
  }

  /* ── Header: border and shadow only once the page has moved ──── */

  if (header) {
    const sentinel = document.createElement('div');
    sentinel.setAttribute('aria-hidden', 'true');
    sentinel.style.cssText =
      'position:absolute;top:0;left:0;width:1px;height:1px;pointer-events:none';
    document.body.prepend(sentinel);

    new IntersectionObserver(
      ([entry]) => header.classList.toggle('is-stuck', !entry.isIntersecting),
      { threshold: 0 }
    ).observe(sentinel);
  }

  /* ── Current-section indicator ───────────────────────────────── */

  const navLinks = nav
    ? Array.from(nav.querySelectorAll('ul a[href^="#"]'))
    : [];
  const sections = navLinks
    .map((a) => document.querySelector(a.getAttribute('href')))
    .filter(Boolean);

  if (sections.length) {
    let current = null;

    const mark = (id) => {
      if (id === current) return;
      current = id;
      navLinks.forEach((a) => {
        const active = a.getAttribute('href') === '#' + id;
        a.classList.toggle('is-active', active);
        if (active) a.setAttribute('aria-current', 'true');
        else a.removeAttribute('aria-current');
      });
    };

    const spy = new IntersectionObserver(
      (entries) => {
        const visible = entries
          .filter((e) => e.isIntersecting)
          .sort((a, b) => a.boundingClientRect.top - b.boundingClientRect.top);
        if (visible.length) mark(visible[0].target.id);
      },
      // Band just below the header: whatever sits there is "current".
      { rootMargin: '-20% 0px -70% 0px', threshold: 0 }
    );
    sections.forEach((s) => spy.observe(s));
  }

  /* ── Scroll reveal (opt-in via .reveal) ──────────────────────── */

  const revealables = document.querySelectorAll('.reveal');
  if (revealables.length) {
    if (reduceMotion.matches) {
      revealables.forEach((el) => el.classList.add('is-visible'));
    } else {
      const io = new IntersectionObserver(
        (entries, obs) => {
          entries.forEach((entry) => {
            if (!entry.isIntersecting) return;
            entry.target.classList.add('is-visible');
            obs.unobserve(entry.target);
          });
        },
        { rootMargin: '0px 0px -12% 0px', threshold: 0.08 }
      );
      revealables.forEach((el) => io.observe(el));
    }
  }

  /* ── Footer year ─────────────────────────────────────────────── */

  const year = document.getElementById('year');
  if (year) year.textContent = String(new Date().getFullYear());
})();

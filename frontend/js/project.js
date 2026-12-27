const menu = document.querySelector('.menu');
const links = document.querySelector('#links');
const navLinks = [...links.querySelectorAll('a')];
const sections = navLinks.map(link => document.querySelector(link.hash));
const compact = matchMedia('(max-width: 733px)');

function setMenu(expanded) {
  menu.hidden = !compact.matches;
  menu.setAttribute('aria-expanded', String(expanded));
  menu.querySelector('use').setAttribute('href', expanded ? '#close' : '#menu');
  links.hidden = compact.matches && !expanded;
}
setMenu(false);
compact.addEventListener('change', () => setMenu(false));
menu.addEventListener('click', () => {
  setMenu(links.hidden);
  if (!links.hidden) navLinks[0].focus();
});
document.addEventListener('click', event => {
  if (!menu.hidden && !links.hidden && !menu.contains(event.target)) setMenu(false);
});
document.addEventListener('keydown', event => {
  if (event.key === 'Escape' && !menu.hidden && !links.hidden) {
    setMenu(false);
    menu.focus();
  }
});

function updateSection() {
  const atBottom = window.scrollY + innerHeight >= document.documentElement.scrollHeight - 2;
  const active = atBottom ? sections.at(-1) :
    sections.filter(section => section.getBoundingClientRect().top <= innerHeight * .4).at(-1) || sections[0];
  for (const link of navLinks) {
    if (link.hash === '#' + active.id) {
      if (!link.hasAttribute('aria-current')) link.setAttribute('aria-current', 'location');
    } else link.removeAttribute('aria-current');
  }
}
window.addEventListener('scroll', updateSection, {passive:true});
window.addEventListener('resize', updateSection);
updateSection();

const gallery = document.querySelector('.gallery');
const shots = [...gallery.querySelectorAll('.shot')];
const [previous, next] = document.querySelectorAll('[data-scroll]');
const viewer = document.querySelector('#lightbox');
const image = viewer.querySelector('#full');
let selected = 0;

function updateControls() {
  previous.disabled = gallery.scrollLeft <= 1;
  next.disabled = gallery.scrollLeft + gallery.clientWidth >= gallery.scrollWidth - 1;
}

for (const button of [previous, next]) {
  button.addEventListener('click', () => {
    const interval = shots[1].offsetLeft - shots[0].offsetLeft;
    const reduceMotion = matchMedia('(prefers-reduced-motion: reduce)').matches;
    gallery.scrollBy({left: Number(button.dataset.scroll) * interval, behavior: reduceMotion ? 'instant' : 'smooth'});
  });
}
gallery.addEventListener('scroll', updateControls, {passive: true});
new ResizeObserver(updateControls).observe(gallery);
updateControls();

function display(index) {
  selected = (index + shots.length) % shots.length;
  const shot = shots[selected];
  image.src = shot.href;
  image.alt = shot.querySelector('img').alt;
  viewer.querySelector('#caption').textContent = shot.querySelector('h3').textContent;
  viewer.querySelector('#counter').textContent = (selected + 1) + ' / ' + shots.length;
}
shots.forEach((shot, index) => {
  shot.addEventListener('click', event => {
    if (event.ctrlKey || event.metaKey || event.shiftKey || !viewer.showModal) return;
    event.preventDefault();
    display(index);
    viewer.showModal();
  });
});
viewer.querySelectorAll('[data-step]').forEach(button => {
  button.addEventListener('click', () => display(selected + Number(button.dataset.step)));
});
viewer.addEventListener('keydown', event => {
  if (event.key === 'ArrowLeft') display(selected - 1);
  if (event.key === 'ArrowRight') display(selected + 1);
});
viewer.addEventListener('click', event => {
  if (event.target === viewer) viewer.close();
});
viewer.querySelector('#dismiss').addEventListener('click', () => viewer.close());

// Preserve download and help links distributed with earlier versions.
if (location.hash === '#/download') location.replace('#download');
if (location.hash === '#/docs') location.replace('finder.html#/docs');

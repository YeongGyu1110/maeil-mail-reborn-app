// 본문 끝(학습 기록의 '내 메모')에 메모를 마크다운으로 그리고, 길면 접어 두었다가 펼치고 접는다 (window.MemoView).
// 앱에만 있는 파일이다. 웹 memo-ui.js의 createMemoView였는데, 웹은 2026-12-01(웹 PR #28)부터 메모를 화면에 고정한 패널에서만
// 보이게 바꾸며 이 보기를 지웠다. 앱은 메모를 본문 끝에서 계속 보인다 (2026-12-13에 정함): 웹이 지운 까닭은 쓰다가 답변을 보러
// 올라가면 쓰던 메모가 화면 밖으로 사라지는 것과 넓은 화면의 나란히 보기였는데, 앱은 메모를 전체 화면 메모 창에서 쓰므로 해당하지 않고,
// 답을 다 읽고 이어서 내 메모를 보는 흐름이 휴대폰에 맞다. 그래서 웹에서 지운 때(웹 42cbcb4)의 코드를 그대로 옮겨 두었다.
// 모양은 memo-view.css에 있다 (마크다운 글자 모양 .memo-md는 웹 memo.css를 그대로 쓴다).
(function () {
  const { loadMarkdown, renderMarkdown } = window.MemoCore;

  const icon = (body, size = 16) => `<svg width="${size}" height="${size}" viewBox="0 0 24 24" fill="none" stroke="currentColor" stroke-width="2" stroke-linecap="round" stroke-linejoin="round" aria-hidden="true">${body}</svg>`;
  const CHEVRON = icon('<polyline points="6 9 12 15 18 9"></polyline>', 15);

  // 마크다운을 그린다. 파서를 받지 못하면 원문을 줄바꿈 그대로 보여준다
  async function paint(container, text) {
    try {
      await loadMarkdown();
      renderMarkdown(container, text);
      container.classList.remove('is-plain');
    } catch (err) {
      console.error(err);
      container.textContent = text;
      container.classList.add('is-plain');
    }
  }

  const COLLAPSED_HEIGHT = 300; // 접었을 때 보이는 높이
  const COLLAPSE_OVER = 440; // 이보다 길 때만 접는다 (몇 줄 더 보자고 펼치게 하지 않도록)
  const LINE_HEIGHT = 27; // 메모 본문 한 줄 높이 (남은 분량을 '약 n줄'로 알려줄 때 쓴다)

  function createMemoView(text, { id }) {
    const el = document.createElement('div');
    el.className = 'memo-view';
    el.style.setProperty('--memo-collapsed', `${COLLAPSED_HEIGHT}px`);
    el.innerHTML = `
      <div class="memo-view-content memo-md" id="memo-content-${id}"></div>
      <div class="memo-view-more" hidden>
        <button type="button" class="memo-view-toggle" aria-expanded="false" aria-controls="memo-content-${id}">
          <span class="memo-view-toggle-label">전체 보기</span>
          <span class="memo-view-toggle-sub"></span>
          ${CHEVRON}
        </button>
      </div>`;
    const content = el.querySelector('.memo-view-content');
    const more = el.querySelector('.memo-view-more');
    const toggle = el.querySelector('.memo-view-toggle');
    const label = toggle.querySelector('.memo-view-toggle-label');
    const sub = toggle.querySelector('.memo-view-toggle-sub');

    let expanded = false;
    let animating = false;
    let cleanup = 0;

    // 길이를 재서 접을지 정한다. 폭이 바뀌거나 이미지가 늦게 들어와 높이가 바뀌면 다시 잰다
    function measure() {
      if (animating) return;
      const full = content.scrollHeight;
      const collapsible = full > COLLAPSE_OVER;
      more.hidden = !collapsible;
      el.classList.toggle('is-collapsed', collapsible && !expanded);
      const hiddenLines = Math.max(1, Math.round((full - COLLAPSED_HEIGHT) / LINE_HEIGHT));
      sub.textContent = expanded ? '' : `약 ${hiddenLines}줄 더`;
      sub.hidden = expanded;
    }

    // max-height를 from에서 to로 옮기며 펼치거나 접는다. switchClass는 시작 높이를 고정한 뒤에 접힘 표시를 바꾼다
    function animate(from, to, switchClass) {
      clearTimeout(cleanup);
      animating = true;
      content.style.maxHeight = `${from}px`;
      switchClass();
      content.getBoundingClientRect(); // 시작 높이를 먼저 그리게 한다
      el.classList.add('is-animating');
      content.style.maxHeight = `${to}px`;
      const finish = () => {
        clearTimeout(cleanup);
        content.removeEventListener('transitionend', finish);
        el.classList.remove('is-animating');
        content.style.maxHeight = '';
        animating = false;
        measure();
      };
      content.addEventListener('transitionend', finish);
      cleanup = setTimeout(finish, 450); // 움직임을 줄인 환경 등에서 transitionend가 오지 않을 때
    }

    function setExpanded(next, { instant = false } = {}) {
      if (next === expanded) return;
      expanded = next;
      toggle.setAttribute('aria-expanded', String(expanded));
      label.textContent = expanded ? '접기' : '전체 보기';
      const switchClass = () => el.classList.toggle('is-collapsed', !expanded);

      if (expanded) {
        if (instant) switchClass();
        else animate(COLLAPSED_HEIGHT, content.scrollHeight, switchClass);
      } else {
        // 접으면 메모가 위로 줄어들어, 읽던 자리가 화면 밖으로 밀려나지 않게 메모 머리를 화면 안으로 데려온다
        const navBottom = (parseFloat(getComputedStyle(document.documentElement).getPropertyValue('--nav-height')) || 52) + 16;
        const top = el.getBoundingClientRect().top;
        if (top < navBottom) window.scrollBy({ top: top - navBottom, behavior: 'instant' });
        if (instant) switchClass();
        else animate(content.scrollHeight, COLLAPSED_HEIGHT, switchClass);
      }
      measure();
    }

    toggle.addEventListener('click', () => setExpanded(!expanded));

    // 접힌 부분의 링크로 키보드 포커스가 들어가면 펼쳐서 보이게 한다
    content.addEventListener('focusin', () => {
      if (!expanded && el.classList.contains('is-collapsed')) setExpanded(true, { instant: true });
    });

    const observer = new ResizeObserver(() => measure());
    observer.observe(content);

    const ready = paint(content, text).then(measure);

    return {
      el,
      ready,
      expand: () => setExpanded(true, { instant: true }),
      destroy() {
        observer.disconnect();
        clearTimeout(cleanup);
      },
    };
  }

  window.MemoView = { createMemoView };
})();

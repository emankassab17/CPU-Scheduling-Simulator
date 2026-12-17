/* =====================================================================
   Nucleus Scheduler - Advanced Command Center (frontend)
   Every scheduling action is executed by the Java backend through the
   REST bridge (WebServer.java -> SimulationController.java -> Scheduler.java).
   This file only renders the JSON state it receives.
   ===================================================================== */
(() => {
  'use strict';

  // ------------------------------------------------------------------
  // Helpers
  // ------------------------------------------------------------------

  const $ = (id) => document.getElementById(id);
  const SVG_NS = 'http://www.w3.org/2000/svg';

  function el(tag, className, text) {
    const node = document.createElement(tag);
    if (className) node.className = className;
    if (text !== undefined && text !== null) node.textContent = text;
    return node;
  }

  function svgEl(tag, attrs) {
    const node = document.createElementNS(SVG_NS, tag);
    if (attrs) Object.keys(attrs).forEach((k) => node.setAttribute(k, attrs[k]));
    return node;
  }

  function fmt(value, digits) {
    if (value === null || value === undefined || Number.isNaN(Number(value))) return '—';
    const d = digits === undefined ? 2 : digits;
    const text = Number(value).toFixed(d);
    return d > 0 ? text.replace(/\.?0+$/, '') : text;
  }

  function dash(value) {
    return value === null || value === undefined ? '—' : String(value);
  }

  function escapeHtml(text) {
    return String(text)
      .replace(/&/g, '&amp;')
      .replace(/</g, '&lt;')
      .replace(/>/g, '&gt;')
      .replace(/"/g, '&quot;')
      .replace(/'/g, '&#39;');
  }

  let gradientCounter = 0;

  const PALETTE = [
    { c1: '#3B82F6', c2: '#1D4ED8', glow: 'rgba(59,130,246,0.50)', line: '#60A5FA' },   // blue
    { c1: '#10B981', c2: '#047857', glow: 'rgba(16,185,129,0.50)', line: '#34D399' },   // emerald
    { c1: '#EC4899', c2: '#7C3AED', glow: 'rgba(168,85,247,0.50)', line: '#C084FC' },   // pink -> violet
    { c1: '#F43F5E', c2: '#BE123C', glow: 'rgba(244,63,94,0.50)', line: '#FB7185' },    // rose
    { c1: '#F59E0B', c2: '#C2410C', glow: 'rgba(245,158,11,0.50)', line: '#FBBF24' },   // amber / orange
    { c1: '#06B6D4', c2: '#0E7490', glow: 'rgba(6,182,212,0.50)', line: '#22D3EE' },    // cyan
    { c1: '#84CC16', c2: '#4D7C0F', glow: 'rgba(132,204,22,0.50)', line: '#A3E635' },   // lime
    { c1: '#6366F1', c2: '#4338CA', glow: 'rgba(99,102,241,0.50)', line: '#818CF8' }    // indigo
  ];

  function colorFor(pid) {
    const n = PALETTE.length;
    return PALETTE[(((pid - 1) % n) + n) % n];
  }

  function applyColorVars(node, pid) {
    const c = colorFor(pid);
    node.style.setProperty('--c1', c.c1);
    node.style.setProperty('--c2', c.c2);
    node.style.setProperty('--glow', c.glow);
  }

  function setRangeFill(input) {
    const min = Number(input.min) || 0;
    const max = Number(input.max) || 0;
    const val = Number(input.value) || 0;
    const pct = max > min ? ((val - min) / (max - min)) * 100 : 0;
    input.style.setProperty('--fill', pct + '%');
  }

  // ------------------------------------------------------------------
  // UI state (view-only; the simulation state lives in Java)
  // ------------------------------------------------------------------

  const ui = {
    data: null,
    selectedId: null,
    autoTimer: null,
    autoBusy: false,
    scrubbing: false,
    seekTimer: null,
    quantumDragging: false,
    logView: 'both',
    logFilter: 'all',
    prevFinished: false,
    prevRunId: null,
    prevLogLength: 0,
    prevKpi: {},
    online: true,
    hoverIndex: -1
  };

  // ------------------------------------------------------------------
  // API bridge
  // ------------------------------------------------------------------

  async function api(path, body, options) {
    const opts = options || {};
    const init = body === undefined
      ? { method: 'GET', cache: 'no-store' }
      : { method: 'POST', headers: { 'Content-Type': 'application/json' }, body: JSON.stringify(body), cache: 'no-store' };

    let response;
    try {
      response = await fetch(path, init);
    } catch (err) {
      setOnline(false);
      return null;
    }

    let json;
    try {
      json = await response.json();
    } catch (err) {
      setOnline(true);
      showToast('error', 'Engine error', 'The Java engine returned an unreadable response (HTTP ' + response.status + ').');
      return null;
    }

    setOnline(true);

    if (json.state) render(json.state);

    if (!json.ok && json.error && !opts.silentError) {
      showToast(opts.errorKind || 'error', opts.errorTitle || 'Action blocked', json.error);
    }

    return json;
  }

  function setOnline(isOnline) {
    if (ui.online === isOnline) return;
    ui.online = isOnline;
    const pill = $('livePill');
    pill.classList.toggle('offline', !isOnline);
    $('liveText').textContent = isOnline ? 'LIVE ENGINE' : 'ENGINE OFFLINE';
    if (!isOnline) {
      stopAuto();
      showToast('error', 'Java engine offline', 'Cannot reach the Java backend. Start it with <b>java Main</b> and keep the console window open.', 9000, true);
    } else {
      showToast('info', 'Engine reconnected', 'The Java backend is responding again.');
      api('/api/state');
    }
  }

  // ------------------------------------------------------------------
  // Rendering
  // ------------------------------------------------------------------

  function render(s) {
    ui.data = s;

    if (ui.selectedId !== null && !s.processes.some((p) => p.id === ui.selectedId)) {
      ui.selectedId = null;
    }

    renderHeader(s);
    renderControls(s);
    renderKpis(s);
    renderGantt(s);
    renderQueue(s);
    renderTable(s);
    renderLog(s);
    renderSummaryPills(s);
    handleFinishToast(s);
  }

  function renderHeader(s) {
    $('metaAlgo').textContent = 'RR · q=' + s.quantum;
    $('metaTime').textContent = 't = ' + s.currentTime;
    $('metaStep').textContent = 'step ' + s.step + ' / ' + s.totalSteps;
  }

  function renderControls(s) {
    const hasProcesses = s.processes.length > 0;

    const slider = $('quantumSlider');
    slider.min = s.minQuantum;
    slider.max = s.maxQuantum;
    if (!ui.quantumDragging) slider.value = s.quantum;
    slider.disabled = s.started;
    setRangeFill(slider);
    $('quantumPill').textContent = (ui.quantumDragging ? slider.value : s.quantum) + 'ms';
    $('qMinus').disabled = s.started || s.quantum <= s.minQuantum;
    $('qPlus').disabled = s.started || s.quantum >= s.maxQuantum;

    const lockedTitle = 'Reset the simulation to change this';
    slider.title = s.started ? lockedTitle : 'Time quantum';

    $('arrivalInput').disabled = s.started;
    $('burstInput').disabled = s.started;
    $('addBtn').disabled = s.started;
    $('addBtn').title = s.started ? 'Please reset the simulation before adding processes!' : 'Add process';

    $('startBtn').disabled = s.started || !hasProcesses;
    $('nextBtn').disabled = !s.started || s.finished;
    $('runBtn').disabled = !s.started || s.finished;
    $('autoBtn').disabled = s.finished || (!s.started && !hasProcesses);
    $('resetBtn').disabled = !s.started;
    $('removeBtn').disabled = s.started || !hasProcesses;
    $('clearBtn').disabled = !hasProcesses && !s.started;

    $('undoBtn').disabled = !s.canUndo;
    $('redoBtn').disabled = !s.canRedo;

    const scrubber = $('scrubber');
    scrubber.max = Math.max(0, s.totalSteps);
    scrubber.disabled = !s.started;
    if (!ui.scrubbing) scrubber.value = s.step;
    setRangeFill(scrubber);
    updateScrubReadout(s, ui.scrubbing ? Number(scrubber.value) : s.step);

    const status = $('statusLine');
    status.classList.toggle('done', !!s.finished);
    $('statusText').textContent = s.warning ? s.message + '  •  ' + s.warning : s.message;
  }

  function updateScrubReadout(s, step) {
    if (!s.started) {
      $('scrubReadout').textContent = 'step 0 / 0';
      return;
    }
    const pending = step !== s.step ? ' → ' + step : '';
    $('scrubReadout').textContent = 'step ' + s.step + pending + ' / ' + s.totalSteps + '  ·  t=' + s.currentTime;
  }

  function setKpi(id, text) {
    const node = $(id);
    if (node.textContent !== text) {
      node.textContent = text;
      if (ui.prevKpi[id] !== undefined) {
        node.classList.remove('bump');
        void node.offsetWidth;
        node.classList.add('bump');
      }
      ui.prevKpi[id] = text;
    }
  }

  function renderKpis(s) {
    const m = s.metrics || {};
    setKpi('kpiWait', m.avgWaiting === null || m.avgWaiting === undefined ? '—' : fmt(m.avgWaiting) + 'ms');
    setKpi('kpiTurn', m.avgTurnaround === null || m.avgTurnaround === undefined ? '—' : fmt(m.avgTurnaround) + 'ms');
    setKpi('kpiUtil', m.cpuUtilization === null || m.cpuUtilization === undefined ? '—' : fmt(m.cpuUtilization, 1) + '%');
    setKpi('kpiCtx', String(m.contextSwitches || 0));

    const pct = Math.max(0, Math.min(100, Number(m.cpuUtilization) || 0));
    $('ringFg').setAttribute('stroke-dasharray', pct + ' ' + (100 - pct));

    drawSparkline($('sparkWait'), m.waitingSeries || [], '#34D399', 70, 26);
  }

  function drawSparkline(svg, values, color, width, height) {
    while (svg.firstChild) svg.removeChild(svg.firstChild);
    svg.setAttribute('viewBox', '0 0 ' + width + ' ' + height);

    if (!values || values.length < 2) {
      svg.appendChild(svgEl('line', {
        x1: 1, y1: height / 2, x2: width - 1, y2: height / 2,
        stroke: color, 'stroke-opacity': '0.35', 'stroke-width': '1.4', 'stroke-dasharray': '3 3'
      }));
      return;
    }

    const min = Math.min.apply(null, values);
    const max = Math.max.apply(null, values);
    const span = max - min || 1;
    const pts = values.map((v, i) => [
      1 + (i / (values.length - 1)) * (width - 2),
      height - 2 - ((v - min) / span) * (height - 4)
    ]);

    let d = 'M' + pts[0][0].toFixed(2) + ' ' + pts[0][1].toFixed(2);
    for (let i = 1; i < pts.length; i++) {
      const [x0, y0] = pts[i - 1];
      const [x1, y1] = pts[i];
      const cx = (x0 + x1) / 2;
      d += ' C' + cx.toFixed(2) + ' ' + y0.toFixed(2) + ' ' + cx.toFixed(2) + ' ' + y1.toFixed(2) + ' ' + x1.toFixed(2) + ' ' + y1.toFixed(2);
    }

    const gid = 'sg' + (++gradientCounter);
    const defs = svgEl('defs');
    const grad = svgEl('linearGradient', { id: gid, x1: '0', y1: '0', x2: '0', y2: '1' });
    grad.appendChild(svgEl('stop', { offset: '0%', 'stop-color': color, 'stop-opacity': '0.28' }));
    grad.appendChild(svgEl('stop', { offset: '100%', 'stop-color': color, 'stop-opacity': '0' }));
    defs.appendChild(grad);
    svg.appendChild(defs);

    const last = pts[pts.length - 1];
    svg.appendChild(svgEl('path', { d: d + ' L' + last[0].toFixed(2) + ' ' + height + ' L' + pts[0][0].toFixed(2) + ' ' + height + ' Z', fill: 'url(#' + gid + ')' }));
    const line = svgEl('path', {
      d: d, class: 'line', stroke: color, fill: 'none',
      'stroke-width': '1.8', 'stroke-linecap': 'round', 'stroke-linejoin': 'round'
    });
    line.style.filter = 'drop-shadow(0 0 3px ' + color + ')';
    svg.appendChild(line);
    svg.appendChild(svgEl('circle', { cx: last[0], cy: last[1], r: '1.9', fill: color }));
  }

  // ---------- Gantt ----------

  function renderGantt(s) {
    const track = $('ganttTrack');
    const icons = $('ganttIcons');
    const ticks = $('ganttTicks');
    const empty = $('ganttEmpty');

    track.replaceChildren();
    icons.replaceChildren();
    ticks.replaceChildren();
    hideTooltip();

    const segments = s.segments || [];
    const scale = Math.max(s.totalTime || 0, s.currentTime || 0, 1);

    $('scaleStart').textContent = '0';
    $('scaleEnd').textContent = s.started ? String(scale) : '';

    if (!s.started) {
      empty.hidden = false;
      empty.textContent = s.processes.length
        ? s.processes.length + ' process(es) loaded — press Start Simulation to build the timeline.'
        : 'Add a process (Arrival + Burst) to begin.';
      return;
    }

    empty.hidden = true;
    const pct = (t) => (t / scale) * 100;

    segments.forEach((seg, i) => {
      const isLatest = i === segments.length - 1 && !s.finished;
      const block = el('div', 'gblock' + (seg.idle ? ' idle' : '') + (isLatest ? ' latest' : ''));
      block.style.left = 'calc(' + pct(seg.start) + '% + 1px)';
      block.style.width = 'calc(' + pct(seg.end - seg.start) + '% - 2px)';
      block.dataset.index = String(i);
      block.textContent = seg.idle ? 'Idle' : seg.name;
      if (!seg.idle) applyColorVars(block, seg.pid);
      track.appendChild(block);

      const icon = el('div', 'gicon' + (seg.idle ? ' idle' : '') + (isLatest ? ' latest' : ''));
      icon.style.left = pct((seg.start + seg.end) / 2) + '%';
      icon.title = seg.idle ? 'CPU idle' : seg.name + ' on CPU';
      if (!seg.idle) applyColorVars(icon, seg.pid);
      icons.appendChild(icon);
    });

    if (s.currentTime < scale) {
      const ghost = el('div', 'gghost');
      ghost.style.left = 'calc(' + pct(s.currentTime) + '% + 1px)';
      ghost.style.width = 'calc(' + pct(scale - s.currentTime) + '% - 2px)';
      ghost.textContent = segments.length === 0
        ? 'Ready at t=0 — press Next Step to dispatch the first process'
        : 'awaiting execution → t=' + scale;
      track.appendChild(ghost);
    }

    if (!s.finished) {
      const now = el('div', 'gnow');
      now.style.left = pct(s.currentTime) + '%';
      now.title = 'Current CPU time: ' + s.currentTime;
      track.appendChild(now);
    }

    drawWorkCurve(track, s, scale);

    const boundaries = [0];
    segments.forEach((seg) => {
      if (boundaries[boundaries.length - 1] !== seg.start) boundaries.push(seg.start);
      boundaries.push(seg.end);
    });
    const uniqueTicks = Array.from(new Set(boundaries)).sort((a, b) => a - b);
    const tickNodes = uniqueTicks.map((t) => {
      const tick = el('span', 'gtick', String(t));
      tick.style.left = pct(t) + '%';
      ticks.appendChild(tick);
      return tick;
    });

    requestAnimationFrame(() => {
      let lastRight = -Infinity;
      tickNodes.forEach((node, i) => {
        const left = node.offsetLeft - node.offsetWidth / 2;
        const isLast = i === tickNodes.length - 1;
        if (left < lastRight + 6 && !isLast) {
          node.classList.add('hidden-label');
        } else {
          lastRight = left + node.offsetWidth;
        }
      });
      track.querySelectorAll('.gblock').forEach((block) => {
        block.classList.toggle('narrow', block.clientWidth < 30);
      });
    });
  }

  function drawWorkCurve(track, s, scale) {
    const segments = s.segments || [];
    if (!segments.length) return;

    const totalWork = s.processes.reduce((sum, p) => sum + p.burst, 0) || 1;
    const points = [[0, 0]];
    let done = 0;
    segments.forEach((seg) => {
      if (!seg.idle) done += seg.duration;
      points.push([seg.end, done / totalWork]);
    });

    const svg = svgEl('svg', { class: 'gcurve', viewBox: '0 0 1000 100', preserveAspectRatio: 'none' });
    const toXY = (p) => [(p[0] / scale) * 1000, 88 - p[1] * 72];
    let d = '';
    points.forEach((p, i) => {
      const [x, y] = toXY(p);
      if (i === 0) {
        d = 'M' + x.toFixed(1) + ' ' + y.toFixed(1);
      } else {
        const [px, py] = toXY(points[i - 1]);
        const cx = (px + x) / 2;
        d += ' C' + cx.toFixed(1) + ' ' + py.toFixed(1) + ' ' + cx.toFixed(1) + ' ' + y.toFixed(1) + ' ' + x.toFixed(1) + ' ' + y.toFixed(1);
      }
    });
    const path = svgEl('path', { d: d });
    const title = svgEl('title');
    title.textContent = 'Cumulative work completed';
    svg.appendChild(title);
    svg.appendChild(path);
    track.appendChild(svg);
  }

  function renderQueue(s) {
    const strip = $('queueStrip');
    strip.replaceChildren();

    strip.appendChild(el('span', 'q-label', 'CPU:'));
    if (s.runningId !== null && s.runningId !== undefined) {
      strip.appendChild(makeChip(s.runningId));
    } else {
      strip.appendChild(el('span', 'queue-chip empty', s.finished ? 'done' : 'idle'));
    }

    strip.appendChild(el('span', 'q-sep'));
    strip.appendChild(el('span', 'q-label', 'Ready Queue:'));

    const queue = s.readyQueue || [];
    if (!queue.length) {
      strip.appendChild(el('span', 'queue-chip empty', 'empty'));
      return;
    }

    const maxShown = 10;
    queue.slice(0, maxShown).forEach((pid, i) => {
      if (i > 0) strip.appendChild(el('span', 'q-arrow', '→'));
      strip.appendChild(makeChip(pid));
    });
    if (queue.length > maxShown) strip.appendChild(el('span', 'q-arrow', '+' + (queue.length - maxShown)));
  }

  function makeChip(pid) {
    const c = colorFor(pid);
    const chip = el('span', 'queue-chip', 'P' + pid);
    chip.style.setProperty('--chip-border', c.c1);
    chip.style.setProperty('--chip-bg', c.glow.replace('0.50', '0.16'));
    chip.style.setProperty('--chip-glow', c.glow.replace('0.50', '0.30'));
    chip.style.setProperty('--chip-text', c.line);
    return chip;
  }

  // ---------- Tooltip ----------

  function segmentTooltipHtml(seg) {
    if (seg.idle) {
      return '<span class="tt-name">Idle</span>: Start=' + seg.start + ', End=' + seg.end + ',<br>'
        + 'Duration=' + seg.duration + ', no process in the ready queue';
    }
    const preempted = seg.preempted
      ? '<span class="tt-yes">Yes</span>'
      : '<span class="tt-no">No</span>';
    const completion = seg.completion === null || seg.completion === undefined ? 'pending' : seg.completion;
    return '<span class="tt-name">' + escapeHtml(seg.name) + '</span>: Start=' + seg.start + ', End=' + seg.end
      + ', Remaining=' + seg.remainingAfter + ',<br>Completion=' + completion + ', Preempted=' + preempted;
  }

  function showTooltipAt(html, x, y) {
    const tip = $('tooltip');
    tip.innerHTML = html;
    tip.classList.add('show');
    const rect = tip.getBoundingClientRect();
    let left = x + 14;
    let top = y + 16;
    if (left + rect.width > window.innerWidth - 8) left = x - rect.width - 14;
    if (top + rect.height > window.innerHeight - 8) top = y - rect.height - 14;
    tip.style.transform = 'none';
    tip.style.left = Math.max(8, left) + 'px';
    tip.style.top = Math.max(8, top) + 'px';
  }

  function hideTooltip() {
    $('tooltip').classList.remove('show');
    ui.hoverIndex = -1;
  }

  // ---------- Results table ----------

  function statusClass(status) {
    switch (status) {
      case 'Running': return 'status-running';
      case 'Completed': return 'status-completed';
      case 'Ready': return 'status-ready';
      default: return 'status-waiting';
    }
  }

  function renderTable(s) {
    const body = $('resultsBody');
    body.replaceChildren();

    if (!s.processes.length) {
      const tr = el('tr', 'placeholder');
      const td = el('td', 'empty-row', 'No processes yet. Enter an Arrival Time and Burst Time above, then press Add Process.');
      td.colSpan = 10;
      tr.appendChild(td);
      body.appendChild(tr);
    }

    s.processes.forEach((p) => {
      const tr = el('tr');
      tr.dataset.id = String(p.id);
      if (p.id === ui.selectedId) tr.classList.add('selected');

      const pidTd = el('td');
      const pid = el('span', 'pid-cell');
      const dot = el('span', 'pid-dot');
      applyColorVars(dot, p.id);
      pid.appendChild(dot);
      pid.appendChild(document.createTextNode(p.name));
      pidTd.appendChild(pid);
      tr.appendChild(pidTd);

      tr.appendChild(el('td', null, String(p.arrival)));
      tr.appendChild(el('td', null, String(p.burst)));
      tr.appendChild(el('td', p.remaining === 0 ? 'dim' : null, String(p.remaining)));
      tr.appendChild(el('td', p.completion === null ? 'dim' : null, dash(p.completion)));
      tr.appendChild(el('td', p.turnaround === null ? 'dim' : null, dash(p.turnaround)));
      tr.appendChild(el('td', p.waiting === null ? 'dim' : null, dash(p.waiting)));
      tr.appendChild(el('td', p.response === null ? 'dim' : null, dash(p.response)));

      const sparkTd = el('td');
      const spark = svgEl('svg', { class: 'row-spark' });
      sparkTd.appendChild(spark);
      tr.appendChild(sparkTd);
      drawSparkline(spark, p.progress || [], colorFor(p.id).line, 104, 20);

      const statusTd = el('td');
      statusTd.appendChild(el('span', 'status-pill ' + statusClass(p.displayStatus), p.displayStatus));
      tr.appendChild(statusTd);

      body.appendChild(tr);
    });

    const m = s.metrics || {};
    const avg = $('averagesLine');
    if (!s.started) {
      avg.textContent = 'Average Statistics will appear after simulation.';
    } else if (!s.finished) {
      avg.textContent = 'Final average statistics will appear when all processes finish.';
    } else {
      avg.innerHTML = 'Average Waiting Time: <b>' + fmt(m.avgWaiting) + '</b>  |  Average Turnaround Time: <b>'
        + fmt(m.avgTurnaround) + '</b>  |  Average Response Time: <b>' + fmt(m.avgResponse) + '</b>';
    }
  }

  // ---------- Log ----------

  function renderLog(s) {
    const list = $('logList');
    list.replaceChildren();

    const showCmd = ui.logView !== 'stack';
    const showStack = ui.logView !== 'cmd';
    const log = s.log || [];
    let latestLine = null;

    if (showCmd) {
      if (showStack) list.appendChild(el('div', 'log-section', 'Command Log'));
      const freshFrom = log.length > ui.prevLogLength ? ui.prevLogLength : log.length;
      const filtered = log
        .map((entry, i) => ({ entry: entry, i: i }))
        .filter((x) => ui.logFilter === 'all' || x.entry.kind === ui.logFilter);

      if (!filtered.length) {
        list.appendChild(el('div', 'log-empty', 'No matching events yet.'));
      }

      filtered.forEach((x) => {
        const line = el('div', 'log-line kind-' + x.entry.kind + (x.i >= freshFrom && ui.prevLogLength > 0 ? ' fresh' : ''));
        line.appendChild(el('span', 't', x.entry.t === null || x.entry.t === undefined ? '[sys]' : '[t=' + x.entry.t + ']'));
        line.appendChild(el('span', 'msg', x.entry.text));
        list.appendChild(line);
        latestLine = line;
      });
    }

    if (showStack) {
      const stack = s.historyStack || [];
      list.appendChild(el('div', 'log-section', 'HistoryStack · ' + stack.length + ' item(s) · top first'));
      if (!stack.length) {
        list.appendChild(el('div', 'log-empty', 'Empty. Scheduler.java pushes an entry for every execution.'));
      }
      stack.forEach((item, i) => {
        const line = el('div', 'stack-line' + (i === 0 ? ' top' : ''));
        line.appendChild(el('span', 'idx', '#' + (stack.length - i)));
        line.appendChild(el('span', 'msg', item));
        list.appendChild(line);
      });
    }

    ui.prevLogLength = log.length;

    if (showCmd && latestLine) {
      list.scrollTop = Math.max(0, latestLine.offsetTop - list.clientHeight + latestLine.offsetHeight + 10);
    } else {
      list.scrollTop = 0;
    }
  }

  function renderSummaryPills(s) {
    const grid = $('summaryGrid');
    grid.replaceChildren();
    if (!s.processes.length) {
      grid.appendChild(el('div', 'empty', 'No processes'));
      return;
    }
    s.processes.forEach((p) => {
      const pill = el('span', 'status-pill ' + statusClass(p.displayStatus), p.name + ' · ' + p.displayStatus);
      pill.title = p.name + ': ' + p.displayStatus + ' (remaining ' + p.remaining + ')';
      grid.appendChild(pill);
    });
  }

  // ---------- Finish toast ----------

  function handleFinishToast(s) {
    if (ui.prevRunId !== null && s.runId === ui.prevRunId && s.finished && !ui.prevFinished && s.summary) {
      stopAuto();
      const sm = s.summary;
      showToast('success', 'Smart Summary',
        'Simulation <b>\'' + escapeHtml(sm.label) + '\'</b> Complete. Avg. Waiting Time: <b>' + fmt(sm.avgWaiting)
        + 'ms</b>. Avg. Turnaround: <b>' + fmt(sm.avgTurnaround) + 'ms</b>. CPU: <b>' + fmt(sm.cpuUtilization, 1)
        + '%</b>.<br>Status: <b>' + escapeHtml(sm.verdict) + '</b>', 10000, true);
    }
    ui.prevFinished = !!s.finished;
    ui.prevRunId = s.runId;
  }

  // ------------------------------------------------------------------
  // Toasts
  // ------------------------------------------------------------------

  function showToast(kind, title, message, duration, allowHtml) {
    const stack = $('toastStack');
    const toast = el('div', 'toast ' + (kind || 'info'));
    const head = el('div', 'toast-head');
    head.appendChild(el('span', 'toast-dot'));
    head.appendChild(el('span', null, title));
    toast.appendChild(head);

    const body = el('div', 'toast-body');
    if (allowHtml) body.innerHTML = message;
    else body.textContent = message;
    toast.appendChild(body);

    const close = el('button', 'toast-close', '×');
    close.setAttribute('aria-label', 'Dismiss');
    close.addEventListener('click', () => dismiss());
    toast.appendChild(close);

    stack.appendChild(toast);
    while (stack.children.length > 4) stack.removeChild(stack.firstChild);

    let timer = setTimeout(dismiss, duration || 4500);
    toast.addEventListener('mouseenter', () => clearTimeout(timer));
    toast.addEventListener('mouseleave', () => { timer = setTimeout(dismiss, 2500); });

    function dismiss() {
      clearTimeout(timer);
      if (!toast.isConnected) return;
      toast.classList.add('out');
      setTimeout(() => toast.remove(), 260);
    }
  }

  // ------------------------------------------------------------------
  // Actions
  // ------------------------------------------------------------------

  function currentQuantum() {
    return Number($('quantumSlider').value);
  }

  async function addProcess() {
    const arrival = $('arrivalInput').value.trim();
    const burst = $('burstInput').value.trim();
    if (arrival === '' || burst === '') {
      showToast('error', 'Missing values', 'Please enter valid numbers!');
      return;
    }
    const result = await api('/api/process/add', { arrival: arrival, burst: burst });
    if (result && result.ok) {
      $('arrivalInput').value = '';
      $('burstInput').value = '';
      $('arrivalInput').focus();
    }
  }

  async function removeSelected() {
    if (ui.selectedId === null) {
      showToast('info', 'Remove process', 'Please select a process first! Click a row in Scheduling Results.');
      return;
    }
    const result = await api('/api/process/remove', { id: ui.selectedId });
    if (result && result.ok) ui.selectedId = null;
  }

  async function clearAll() {
    stopAuto();
    ui.selectedId = null;
    await api('/api/process/clear', {});
  }

  async function startSimulation() {
    await api('/api/simulate/start', { quantum: currentQuantum() });
  }

  async function nextStep() {
    if (!ui.data || !ui.data.started || ui.data.finished) return;
    await api('/api/simulate/step', {});
  }

  async function runToEnd() {
    stopAuto();
    await api('/api/simulate/run', {});
  }

  async function resetSimulation() {
    stopAuto();
    await api('/api/simulate/reset', {});
  }

  async function undo() {
    stopAuto();
    await api('/api/history/undo', {});
  }

  async function redo() {
    stopAuto();
    await api('/api/history/redo', {});
  }

  async function sendQuantum(q) {
    await api('/api/settings', { quantum: q });
  }

  // ---------- Auto play ----------

  async function startAuto() {
    if (!ui.data) return;
    if (!ui.data.started) {
      const result = await api('/api/simulate/start', { quantum: currentQuantum() });
      if (!result || !result.ok) return;
    }
    if (ui.data.finished) return;

    ui.autoTimer = setInterval(async () => {
      if (ui.autoBusy) return;
      ui.autoBusy = true;
      const result = await api('/api/simulate/step', {});
      ui.autoBusy = false;
      if (!result || !result.ok || (ui.data && ui.data.finished)) stopAuto();
    }, 750);
    updateAutoButton();
  }

  function stopAuto() {
    if (ui.autoTimer) {
      clearInterval(ui.autoTimer);
      ui.autoTimer = null;
    }
    updateAutoButton();
  }

  function updateAutoButton() {
    const running = !!ui.autoTimer;
    $('autoBtn').classList.toggle('is-active', running);
    $('autoLabel').textContent = running ? 'Pause' : 'Auto Play';
  }

  // ---------- Scrubber ----------

  function onScrubInput() {
    const scrubber = $('scrubber');
    ui.scrubbing = true;
    stopAuto();
    setRangeFill(scrubber);
    if (ui.data) updateScrubReadout(ui.data, Number(scrubber.value));
    clearTimeout(ui.seekTimer);
    ui.seekTimer = setTimeout(() => {
      api('/api/simulate/seek', { step: Number(scrubber.value) });
    }, 70);
  }

  async function onScrubChange() {
    clearTimeout(ui.seekTimer);
    const step = Number($('scrubber').value);
    ui.scrubbing = false;
    await api('/api/simulate/seek', { step: step });
  }

  // ------------------------------------------------------------------
  // Compare
  // ------------------------------------------------------------------

  async function openCompare() {
    const result = await api('/api/compare', {}, { errorTitle: 'Compare' });
    if (!result || !result.ok || !result.compare) return;
    renderCompare(result.compare);
    const modal = $('compareModal');
    modal.classList.add('open');
    modal.setAttribute('aria-hidden', 'false');
    $('compareClose').focus();
  }

  function closeCompare() {
    const modal = $('compareModal');
    modal.classList.remove('open');
    modal.setAttribute('aria-hidden', 'true');
  }

  function renderCompare(cmp) {
    const body = $('compareBody');
    body.replaceChildren();

    const legend = el('div', 'cmp-legend');
    legend.innerHTML = 'Best average waiting time: <b>q = ' + cmp.bestQuantum + '</b>. '
      + 'Bars show average waiting time (shorter is better).';
    body.appendChild(legend);

    const maxWait = Math.max.apply(null, cmp.rows.map((r) => Number(r.avgWaiting) || 0).concat([1]));
    const started = ui.data && ui.data.started;

    const table = el('table', 'cmp-table');
    const thead = el('thead');
    const headRow = el('tr');
    ['Quantum', 'Avg. Waiting', '', 'Avg. Turnaround', 'Avg. Response', 'Context Sw.', 'Makespan', ''].forEach((h) => {
      headRow.appendChild(el('th', null, h));
    });
    thead.appendChild(headRow);
    table.appendChild(thead);

    const tbody = el('tbody');
    cmp.rows.forEach((row) => {
      const tr = el('tr');
      if (row.quantum === cmp.currentQuantum) tr.classList.add('current');
      if (row.quantum === cmp.bestQuantum) tr.classList.add('best');

      const qTd = el('td', null, 'q = ' + row.quantum);
      if (row.quantum === cmp.bestQuantum) qTd.appendChild(el('span', 'cmp-tag best', 'BEST'));
      if (row.quantum === cmp.currentQuantum) qTd.appendChild(el('span', 'cmp-tag cur', 'CURRENT'));
      tr.appendChild(qTd);

      tr.appendChild(el('td', null, fmt(row.avgWaiting) + 'ms'));

      const barTd = el('td', 'cmp-bar-cell');
      const bar = el('div', 'cmp-bar');
      const fill = el('span');
      fill.style.width = '0%';
      bar.appendChild(fill);
      barTd.appendChild(bar);
      tr.appendChild(barTd);
      requestAnimationFrame(() => { fill.style.width = ((Number(row.avgWaiting) || 0) / maxWait * 100) + '%'; });

      tr.appendChild(el('td', null, fmt(row.avgTurnaround) + 'ms'));
      tr.appendChild(el('td', null, fmt(row.avgResponse) + 'ms'));
      tr.appendChild(el('td', null, String(row.contextSwitches)));
      tr.appendChild(el('td', null, String(row.makespan)));

      const applyTd = el('td');
      const apply = el('button', 'btn cmp-apply', 'Use');
      apply.disabled = started || row.quantum === cmp.currentQuantum;
      apply.title = started ? 'Reset the simulation first to change the quantum' : 'Set time quantum to ' + row.quantum;
      apply.addEventListener('click', async () => {
        const result = await api('/api/settings', { quantum: row.quantum });
        if (result && result.ok) {
          closeCompare();
          showToast('info', 'Quantum updated', 'Time Quantum set to ' + row.quantum + 'ms.');
        }
      });
      applyTd.appendChild(apply);
      tr.appendChild(applyTd);

      tbody.appendChild(tr);
    });
    table.appendChild(tbody);
    body.appendChild(table);
  }

  // ------------------------------------------------------------------
  // Export
  // ------------------------------------------------------------------

  function download(filename, mime, content) {
    const blob = new Blob([content], { type: mime });
    const url = URL.createObjectURL(blob);
    const a = el('a');
    a.href = url;
    a.download = filename;
    document.body.appendChild(a);
    a.click();
    a.remove();
    setTimeout(() => URL.revokeObjectURL(url), 1500);
  }

  function stamp() {
    const d = new Date();
    const pad = (n) => String(n).padStart(2, '0');
    return d.getFullYear() + pad(d.getMonth() + 1) + pad(d.getDate()) + '-' + pad(d.getHours()) + pad(d.getMinutes()) + pad(d.getSeconds());
  }

  function runStateLabel(s) {
    if (s.finished) return 'Completed';
    if (s.started) return 'In progress (t=' + s.currentTime + ', step ' + s.step + '/' + s.totalSteps + ')';
    return 'Not started';
  }

  function csvCell(value) {
    if (value === null || value === undefined) return '';
    const text = String(value);
    return /[",\r\n]/.test(text) ? '"' + text.replace(/"/g, '""') + '"' : text;
  }

  function exportCsv() {
    const s = ui.data;
    if (!s || !s.processes.length) {
      showToast('info', 'Nothing to export', 'Add processes (and run the simulation) first.');
      return;
    }
    const m = s.metrics || {};
    const rows = [
      ['Nucleus Scheduler Report'],
      ['Algorithm', s.algorithmName],
      ['Time Quantum', s.quantum],
      ['Status', runStateLabel(s)],
      ['Generated', new Date().toLocaleString()],
      [],
      ['Process ID', 'Arrival Time', 'Burst Time', 'Remaining Time', 'Completion Time', 'Turnaround Time', 'Waiting Time', 'Response Time', 'Status']
    ];
    s.processes.forEach((p) => {
      rows.push([p.name, p.arrival, p.burst, p.remaining, p.completion, p.turnaround, p.waiting, p.response, p.displayStatus]);
    });
    rows.push([]);
    rows.push(['Average Waiting Time', fmt(m.avgWaiting)]);
    rows.push(['Average Turnaround Time', fmt(m.avgTurnaround)]);
    rows.push(['Average Response Time', fmt(m.avgResponse)]);
    rows.push(['CPU Utilization (%)', fmt(m.cpuUtilization)]);
    rows.push(['Context Switches', m.contextSwitches || 0]);
    rows.push([]);
    rows.push(['Gantt Segment', 'Process', 'Start', 'End', 'Duration', 'Remaining After', 'Preempted']);
    (s.segments || []).forEach((seg, i) => {
      rows.push([i + 1, seg.name, seg.start, seg.end, seg.duration, seg.idle ? '' : seg.remainingAfter, seg.idle ? '' : (seg.preempted ? 'Yes' : 'No')]);
    });
    const csv = rows.map((r) => r.map(csvCell).join(',')).join('\r\n');
    download('nucleus-report-' + stamp() + '.csv', 'text/csv;charset=utf-8', '﻿' + csv);
    showToast('success', 'Export complete', 'CSV report downloaded.');
  }

  function exportJson() {
    const s = ui.data;
    if (!s) return;
    const payload = { exportedAt: new Date().toISOString(), engine: 'Java Scheduler (Round Robin)', state: s };
    download('nucleus-state-' + stamp() + '.json', 'application/json', JSON.stringify(payload, null, 2));
    showToast('success', 'Export complete', 'JSON snapshot downloaded.');
  }

  function buildReportHtml(s) {
    const m = s.metrics || {};
    const scale = Math.max(s.totalTime || 0, s.currentTime || 0, 1);

    const gantt = (s.segments || []).map((seg) => {
      const c = seg.idle ? { c1: '#CBD5E1', c2: '#94A3B8' } : colorFor(seg.pid);
      const width = ((seg.end - seg.start) / scale) * 100;
      return '<div class="seg" style="width:' + width + '%;background:linear-gradient(135deg,' + c.c1 + ',' + c.c2 + ')">'
        + '<span>' + escapeHtml(seg.name) + '</span><em>' + seg.start + '–' + seg.end + '</em></div>';
    }).join('');

    const rows = s.processes.map((p) => '<tr><td>' + escapeHtml(p.name) + '</td><td>' + p.arrival + '</td><td>' + p.burst + '</td><td>'
      + p.remaining + '</td><td>' + dash(p.completion) + '</td><td>' + dash(p.turnaround) + '</td><td>' + dash(p.waiting)
      + '</td><td>' + dash(p.response) + '</td><td>' + escapeHtml(p.displayStatus) + '</td></tr>').join('');

    const log = (s.log || []).map((e) => '<div>' + (e.t === null ? '[sys]' : '[t=' + e.t + ']') + ' ' + escapeHtml(e.text) + '</div>').join('');

    return '<!DOCTYPE html><html><head><meta charset="utf-8"><title>Nucleus Scheduler Report</title><style>'
      + 'body{font-family:Inter,Segoe UI,Arial,sans-serif;color:#111827;margin:32px;font-size:13px}'
      + 'h1{margin:0 0 4px;font-size:22px;color:#1E3A8A}h2{font-size:15px;margin:22px 0 8px;color:#1F2937}'
      + '.meta{color:#4B5563;margin-bottom:14px}.kpis{display:flex;gap:12px;flex-wrap:wrap}'
      + '.kpi{border:1px solid #E5E7EB;border-radius:8px;padding:10px 14px;min-width:150px}.kpi b{display:block;font-size:18px;color:#047857}'
      + '.gantt{display:flex;border:1px solid #E5E7EB;border-radius:6px;overflow:hidden;height:46px}'
      + '.seg{color:#fff;display:flex;flex-direction:column;align-items:center;justify-content:center;border-right:1px solid #fff;min-width:0;overflow:hidden;-webkit-print-color-adjust:exact;print-color-adjust:exact}'
      + '.seg span{font-weight:700;font-size:12px}.seg em{font-style:normal;font-size:10px;opacity:.9}'
      + 'table{border-collapse:collapse;width:100%}th,td{border:1px solid #E5E7EB;padding:6px 8px;text-align:center}th{background:#F3F4F6}'
      + '.log{font-family:Consolas,monospace;font-size:11.5px;column-count:2;column-gap:28px}'
      + '@media print{body{margin:12mm}}</style></head><body>'
      + '<h1>Nucleus Scheduler — Simulation Report</h1>'
      + '<div class="meta">Algorithm: <b>' + escapeHtml(s.algorithmName) + '</b> &nbsp;|&nbsp; Time Quantum: <b>' + s.quantum
      + '</b> &nbsp;|&nbsp; Status: <b>' + escapeHtml(runStateLabel(s)) + '</b> &nbsp;|&nbsp; Generated: ' + escapeHtml(new Date().toLocaleString()) + '</div>'
      + '<div class="kpis"><div class="kpi">Avg. Waiting Time<b>' + fmt(m.avgWaiting) + '</b></div>'
      + '<div class="kpi">Avg. Turnaround Time<b>' + fmt(m.avgTurnaround) + '</b></div>'
      + '<div class="kpi">Avg. Response Time<b>' + fmt(m.avgResponse) + '</b></div>'
      + '<div class="kpi">CPU Utilization<b>' + fmt(m.cpuUtilization, 1) + '%</b></div>'
      + '<div class="kpi">Context Switches<b>' + (m.contextSwitches || 0) + '</b></div></div>'
      + '<h2>Gantt Chart</h2>' + (gantt ? '<div class="gantt">' + gantt + '</div>' : '<p>No execution yet.</p>')
      + '<h2>Scheduling Results</h2><table><thead><tr><th>Process ID</th><th>Arrival Time</th><th>Burst Time</th><th>Remaining Time</th>'
      + '<th>Completion Time</th><th>Turnaround Time</th><th>Waiting Time</th><th>Response Time</th><th>Status</th></tr></thead><tbody>'
      + rows + '</tbody></table>'
      + '<h2>Execution Log</h2><div class="log">' + log + '</div>'
      + '<script>window.addEventListener("load",function(){setTimeout(function(){window.print()},300)});<\/script>'
      + '</body></html>';
  }

  function exportPrintable() {
    const s = ui.data;
    if (!s || !s.processes.length) {
      showToast('info', 'Nothing to export', 'Add processes (and run the simulation) first.');
      return;
    }
    const html = buildReportHtml(s);
    const win = window.open('', '_blank');
    if (win) {
      win.document.open();
      win.document.write(html);
      win.document.close();
    } else {
      download('nucleus-report-' + stamp() + '.html', 'text/html', html);
      showToast('info', 'Pop-up blocked', 'The report was downloaded as an HTML file instead. Open it and press Ctrl+P.');
    }
  }

  // ------------------------------------------------------------------
  // Theme
  // ------------------------------------------------------------------

  function applyTheme(theme) {
    const t = theme === 'light' ? 'light' : 'dark';
    document.documentElement.setAttribute('data-theme', t);
    $('themeSelect').value = t;
    $('themeToggle').checked = t === 'dark';
    try { localStorage.setItem('nucleus-theme', t); } catch (e) { /* storage unavailable */ }
  }

  function loadTheme() {
    let saved = null;
    try { saved = localStorage.getItem('nucleus-theme'); } catch (e) { saved = null; }
    applyTheme(saved || 'dark');
  }

  // ------------------------------------------------------------------
  // Wiring
  // ------------------------------------------------------------------

  function wire() {
    // Algorithm
    document.querySelectorAll('#algoPills .seg-pill').forEach((pill) => {
      pill.addEventListener('click', () => {
        api('/api/settings', { algorithm: pill.dataset.algo }, { errorKind: 'info', errorTitle: pill.dataset.algo + ' unavailable' });
      });
    });
    $('algoSelect').addEventListener('change', async (e) => {
      const value = e.target.value;
      if (value !== 'RR') {
        await api('/api/settings', { algorithm: value }, { errorKind: 'info', errorTitle: value + ' unavailable' });
        e.target.value = 'RR';
      }
    });

    // Quantum
    const slider = $('quantumSlider');
    slider.addEventListener('input', () => {
      ui.quantumDragging = true;
      setRangeFill(slider);
      $('quantumPill').textContent = slider.value + 'ms';
    });
    slider.addEventListener('change', async () => {
      ui.quantumDragging = false;
      await sendQuantum(Number(slider.value));
    });
    $('qMinus').addEventListener('click', () => {
      if (ui.data) sendQuantum(Math.max(ui.data.minQuantum, ui.data.quantum - 1));
    });
    $('qPlus').addEventListener('click', () => {
      if (ui.data) sendQuantum(Math.min(ui.data.maxQuantum, ui.data.quantum + 1));
    });

    // Actions
    $('compareBtn').addEventListener('click', openCompare);
    $('compareClose').addEventListener('click', closeCompare);
    $('compareModal').addEventListener('click', (e) => {
      if (e.target === $('compareModal')) closeCompare();
    });

    const exportBtn = $('exportBtn');
    const exportMenu = $('exportMenu');
    exportBtn.addEventListener('click', (e) => {
      e.stopPropagation();
      const open = !exportMenu.classList.contains('open');
      exportMenu.classList.toggle('open', open);
      exportBtn.setAttribute('aria-expanded', String(open));
    });
    exportMenu.addEventListener('click', (e) => {
      const item = e.target.closest('button[data-export]');
      if (!item) return;
      exportMenu.classList.remove('open');
      exportBtn.setAttribute('aria-expanded', 'false');
      if (item.dataset.export === 'csv') exportCsv();
      else if (item.dataset.export === 'json') exportJson();
      else exportPrintable();
    });
    document.addEventListener('click', (e) => {
      if (!e.target.closest('.dropdown')) {
        exportMenu.classList.remove('open');
        exportBtn.setAttribute('aria-expanded', 'false');
      }
    });

    // Theme
    $('themeToggle').addEventListener('change', (e) => applyTheme(e.target.checked ? 'dark' : 'light'));
    $('themeSelect').addEventListener('change', (e) => applyTheme(e.target.value));

    // Process + simulation
    $('addBtn').addEventListener('click', addProcess);
    [$('arrivalInput'), $('burstInput')].forEach((input) => {
      input.addEventListener('keydown', (e) => {
        if (e.key === 'Enter') {
          e.preventDefault();
          if (input.id === 'arrivalInput' && $('burstInput').value.trim() === '') $('burstInput').focus();
          else addProcess();
        }
      });
    });
    $('startBtn').addEventListener('click', startSimulation);
    $('nextBtn').addEventListener('click', nextStep);
    $('autoBtn').addEventListener('click', () => { if (ui.autoTimer) stopAuto(); else startAuto(); });
    $('runBtn').addEventListener('click', runToEnd);
    $('resetBtn').addEventListener('click', resetSimulation);
    $('removeBtn').addEventListener('click', removeSelected);
    $('clearBtn').addEventListener('click', clearAll);

    // Table selection
    $('resultsBody').addEventListener('click', (e) => {
      const row = e.target.closest('tr[data-id]');
      if (!row) return;
      const id = Number(row.dataset.id);
      ui.selectedId = ui.selectedId === id ? null : id;
      $('resultsBody').querySelectorAll('tr[data-id]').forEach((tr) => {
        tr.classList.toggle('selected', Number(tr.dataset.id) === ui.selectedId);
      });
    });

    // Gantt tooltip
    const track = $('ganttTrack');
    track.addEventListener('mousemove', (e) => {
      const block = e.target.closest('.gblock');
      if (!block || !ui.data) {
        hideTooltip();
        return;
      }
      const seg = ui.data.segments[Number(block.dataset.index)];
      if (!seg) return;
      showTooltipAt(segmentTooltipHtml(seg), e.clientX, e.clientY);
    });
    track.addEventListener('mouseleave', hideTooltip);
    window.addEventListener('scroll', hideTooltip, { passive: true });

    // Scrubber
    const scrubber = $('scrubber');
    scrubber.addEventListener('input', onScrubInput);
    scrubber.addEventListener('change', onScrubChange);

    // Sidebar
    $('collapseBtn').addEventListener('click', () => {
      const panel = $('sidePanel');
      panel.classList.toggle('collapsed');
      $('collapseBtn').setAttribute('aria-label', panel.classList.contains('collapsed') ? 'Expand panel' : 'Collapse panel');
    });
    $('logViewSelect').addEventListener('change', (e) => {
      ui.logView = e.target.value;
      if (ui.data) renderLog(ui.data);
    });
    $('logFilter').addEventListener('change', (e) => {
      ui.logFilter = e.target.value;
      if (ui.data) renderLog(ui.data);
    });
    $('undoBtn').addEventListener('click', undo);
    $('redoBtn').addEventListener('click', redo);

    // Keyboard shortcuts
    document.addEventListener('keydown', (e) => {
      if (e.key === 'Escape') {
        closeCompare();
        exportMenu.classList.remove('open');
        return;
      }
      const tag = (e.target.tagName || '').toLowerCase();
      if (tag === 'input' || tag === 'select' || tag === 'textarea') return;
      const mod = e.ctrlKey || e.metaKey;
      if (mod && e.key.toLowerCase() === 'z' && !e.shiftKey) {
        e.preventDefault();
        if (ui.data && ui.data.canUndo) undo();
      } else if (mod && (e.key.toLowerCase() === 'y' || (e.key.toLowerCase() === 'z' && e.shiftKey))) {
        e.preventDefault();
        if (ui.data && ui.data.canRedo) redo();
      } else if (e.key === 'ArrowRight' && !mod) {
        if (ui.data && ui.data.started && !ui.data.finished) {
          e.preventDefault();
          nextStep();
        }
      }
    });

    window.addEventListener('resize', () => {
      if (ui.data) renderGantt(ui.data);
    });
  }

  async function heartbeat() {
    try {
      const res = await fetch('/api/ping', { cache: 'no-store' });
      setOnline(res.ok);
    } catch (e) {
      setOnline(false);
    }
  }

  // ------------------------------------------------------------------
  // Boot
  // ------------------------------------------------------------------

  loadTheme();
  wire();
  setRangeFill($('quantumSlider'));
  setRangeFill($('scrubber'));
  api('/api/state');
  setInterval(heartbeat, 4000);
})();

/* exported MP3Quran */
// MP3Quran v4 — keep the recitation code with its own audio and timings.
const MP3Quran = (() => {
  const origin = 'https://api.mp3quran.net';
  const styles = { murattal: 'مرتل', mujawwad: 'مجود', muallim: 'معلم', featured: 'مختارات', archival: 'أرشيف' };

  async function json(url, signal) {
    const response = await fetch(url, { signal: signal || AbortSignal.timeout(12000) });
    if (!response.ok) throw new Error('MP3Quran HTTP ' + response.status);
    return response.json();
  }

  async function list(resource, locale) {
    let url = origin + '/v4/' + resource + '?limit=200&locale=' + locale;
    const result = [], seen = new Set();
    while (url) {
      if (seen.has(url) || !url.startsWith(origin + '/v4/' + resource + '?')) throw new Error('Invalid catalogue cursor');
      seen.add(url);
      const { data, links } = await json(url);
      result.push(...data);
      url = links?.next ? new URL(links.next, origin).href : null;
    }
    return result;
  }

  async function catalogue(locale) {
    const [rows, chapters] = await Promise.all([list('recitations', locale), list('surahs', locale)]);
    const groups = new Map();
    for (const row of rows) {
      const { reciter, code, audio, coverage } = row;
      if (!coverage.surahs.length || !audio.base.startsWith('https://') || !audio.files.original) continue;
      if (!groups.has(reciter.code)) {
        groups.set(reciter.code, { id: reciter.code, name: reciter.name, moshaf: [] });
      }
      const group = groups.get(reciter.code);
      const style = locale === 'ar' ? styles[row.style] || row.style : row.style;
      const label = row.riwayahs.map(r => r.name || r.code).join(' / ');
      group.moshaf.push({
        id: code, name: [label, style, code.split('/')[1]].filter(Boolean).join(' · '),
        server: audio.base, template: audio.files.original, timed: row.has_ayah_timings,
        hafs: row.riwayahs.length === 1 && row.riwayahs[0].code === 'hafs_an_asim',
        surah_list: coverage.surahs.join(',')
      });
    }
    const surahs = chapters.map(s => ({ n: s.number, name: s.name })).sort((a,b) => a.n - b.n);
    if (!groups.size || surahs.length !== 114 || surahs.some((s,i) => s.n !== i+1)) throw new Error('Incomplete catalogue');
    return { reciters: [...groups.values()], surahs };
  }

  function audioUrl(m, n) {
    if (!m || !n) return '';
    return new URL(m.template.replace('{surah:03d}', String(n).padStart(3,'0')), m.server).href;
  }

  function endpoint(m, n, kind) {
    return origin + '/v4/recitations/' + m.id + '/surahs/' + n + '/' + kind + '-timings' + (kind === 'word' ? '?include=text' : '');
  }

  function intervals(rows, word) {
    const result = [];
    for (const row of rows) {
      const [ayah, from, to] = word ? [row[0], row[2], row[3]] : row;
      if (!Number.isInteger(ayah) || ayah < 1 || !Number.isFinite(from) || from < 0 ||
          !Number.isFinite(to) || to <= from || (word && (!Number.isInteger(row[1]) || row[1] < 1))) continue;
      result.push({ ayah, word: word ? row[1] : null, timestamp_from: from, timestamp_to: to });
    }
    result.sort((a,b) => a.timestamp_from - b.timestamp_from);
    let until = 0;
    for (const item of result) item.until = until = Math.max(until, item.timestamp_to);
    return result;
  }

  async function timings(m, n, kind, signal) {
    const { data } = await json(endpoint(m,n,kind), signal);
    if (data.surah !== n) throw new Error('Timing surah mismatch');
    if (kind === 'ayah') return intervals(data.ayahs, false);
    const counts = new Map(data.text.ayahs.map(([ayah, tokens]) => [ayah, tokens.length]));
    return { rows: intervals(data.words, true), edition: data.text.edition, counts };
  }

  function after(rows, ms) {
    let lo = 0, hi = rows.length;
    while (lo < hi) {
      const mid = (lo + hi) >> 1;
      if (rows[mid].timestamp_from <= ms) lo = mid + 1;
      else hi = mid;
    }
    return lo;
  }

  // A pause, an overlap ending, or a new occurrence can all change the highlight.
  function nextChange(rows, ms) {
    let i = after(rows, ms);
    let next = rows[i]?.timestamp_from ?? Infinity;
    while (i && rows[i-1].until > ms) {
      const end = rows[--i].timestamp_to;
      if (end > ms) next = Math.min(next,end);
    }
    return next;
  }

  function at(rows, ms) {
    let lo = after(rows, ms);
    const active = [];
    while (lo && rows[lo-1].until > ms) {
      const row = rows[--lo];
      if (row.timestamp_to > ms) active.push(row);
    }
    return active;
  }

  const textUrl = n => origin + '/v4/surahs/' + n + '/text';

  async function text(n, count) {
    const { data } = await json(textUrl(n));
    if (data.edition !== 'hafs' || data.surah !== n || data.ayahs.length !== count)
      throw new Error('Unexpected mushaf edition or verse count');
    return data.ayahs.map(([numberInSurah, tokens], i) => {
      if (numberInSurah !== i + 1 || !tokens.length) throw new Error('Invalid ayah');
      const text = tokens.map(t => t[1]).join(' ');
      return { numberInSurah, text, textPrint: text, textSimple: tokens.map(t => t[2] || t[1]).join(' ') };
    });
  }

  return { catalogue, audioUrl, endpoint, timings, at, nextChange, text, textUrl };
})();

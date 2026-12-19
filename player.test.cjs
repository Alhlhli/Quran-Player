// Run with node --test player.test.cjs. No network or third-party packages.
const { test } = require('node:test');
const assert = require('node:assert/strict');
const vm = require('node:vm');
const { readFileSync } = require('node:fs');
const source = name => readFileSync(__dirname + '/' + name, 'utf8');

function client(fetch) {
  return vm.runInNewContext(source('mp3quran.js') + '\nMP3Quran', { URL, AbortSignal, fetch });
}

test('Follows cursors, groups recordings and uses each original audio template', async () => {
  const api = client(async url => {
    const { pathname, searchParams } = new URL(url);
    assert.equal(searchParams.get('locale'), 'en');
    if (pathname.endsWith('/surahs')) return Response.json({ data: Array.from({length:114}, (_,i) => ({number:i+1})) });
    const second = searchParams.has('cursor');
    return Response.json({ data:[{
      reciter:{code:'reader', name:'Reader'}, code:second ? 'reader/r2' : 'reader/r1',
      coverage:{surahs:[1,2]}, riwayahs:[{code:'hafs_an_asim'}], style:'murattal',
      audio:{base:second ? 'https://audio.test/b/' : 'https://audio.test/a/',files:{original:'{surah:03d}.mp3'}}
    }], links:{next:second ? null : '/v4/recitations?locale=en&cursor=2'} });
  });
  const {reciters,surahs} = await api.catalogue('en');
  assert.equal(reciters.length,1);
  assert.equal(surahs.length,114);
  assert.equal(api.audioUrl(reciters[0].moshaf[1],2),'https://audio.test/b/002.mp3');
});

test('Pauses, overlapping words, repeated occurrences, and exclusive end times', async () => {
  const api = client(async url => {
    assert.ok(url.endsWith('/reader/r1/surahs/4/word-timings?include=text'));
    return Response.json({data:{surah:4,text:{edition:'hafs',ayahs:[[1,[[1],[2]]]]},
      words:[[1,1,100,220,1],[1,2,150,200,1],[1,1,300,400,2]]}});
  });
  const {rows,counts} = await api.timings({id:'reader/r1'},4,'word');
  assert.equal(counts.get(1),2);
  for (const [ms, expected] of [[0,''],[100,'1'],[170,'21'],[200,'1'],[220,''],[300,'1'],[400,'']])
    assert.equal(api.at(rows,ms).map(t=>t.word).join(''),expected);
  for (const [ms,next] of [[0,100],[100,150],[170,200],[200,220],[220,300],[300,400],[400,Infinity]])
    assert.equal(api.nextChange(rows,ms),next);
});

test('Rejects a mismatched surah and excludes the introduction from ayah numbering', async () => {
  const api = client(async () => Response.json({data:{surah:2,ayahs:[[-1,0,5],[0,5,10],[1,10,15]]}}));
  const m = {id:'reader/r1'};
  await assert.rejects(api.timings(m,1,'ayah'), /mismatch/);
  const rows = await api.timings(m,2,'ayah');
  assert.equal(rows.length,1);
  assert.equal(api.at(rows,10)[0].ayah,1);
});

test('Offline audio returns the requested byte range or 416', async () => {
  const range = vm.runInNewContext(source('sw.js') + '\naudioRange', {self:{addEventListener(){}}, Response});
  const file = () => new Response('abcdefghij');
  const part = await range(file(),'bytes=3-5');
  assert.equal(part.status,206);
  assert.equal(await part.text(),'def');
  assert.equal(await (await range(file(),'bytes=-2')).text(),'ij');
  assert.equal((await range(file(),'bytes=10-')).status,416);
});

test('QCF page ranges cover all 6,236 verses without gaps', () => {
  const {QCF_DATA} = vm.runInNewContext(source('qcf-data.js') + '\nwindow', {window:{}});
  let count = 0;
  const pages = new Set();
  for (let n=1;n<=114;n++) {
    const {g,p} = QCF_DATA[n];
    let next=1;
    for (const [first,last,page] of p) {
      assert.equal(first,next);
      next=last+1;
      pages.add(page);
    }
    assert.equal(g.length,next-1);
    assert.ok(g.every(v=>v.trim().length));
    count+=g.length;
  }
  assert.equal(count,6236);
  assert.equal(pages.size,604);
});

test('Live Hafs word positions match all QCF pages', {skip: !process.env.LIVE_QURAN}, async () => {
  const {QCF_DATA} = vm.runInNewContext(source('qcf-data.js') + '\nwindow', {window:{}});
  const api = client(fetch);
  let n = 0;
  await Promise.all(Array.from({length: 4}, async () => {
    while (n < 114) {
      const chapter = ++n;
      const {g, extra} = QCF_DATA[chapter];
      const {data} = await (await fetch(api.textUrl(chapter), {signal: AbortSignal.timeout(20000)})).json();
      assert.equal(data.edition,'hafs');
      assert.equal(data.ayahs.length,g.length);
      for (const [verse, words] of data.ayahs) {
        const count = g[verse-1].replace(/\s/g,'').length - 1 - (extra?.[verse]?.length || 0);
        assert.equal(count,words.length,chapter + ':' + verse);
      }
    }
  }));
});

test('Printed page rows include the surah heading and basmalah in their own slots', () => {
  const {QCF_DATA} = vm.runInNewContext(source('qcf-data.js') + '\nwindow', {window:{}});
  const rows = Array(605).fill(0);
  for (const [number, chapter] of Object.entries(QCF_DATA)) {
    const start = chapter.p[0][2];
    rows[chapter.bannerPage ?? start]++;
    if (number !== '1' && number !== '9') rows[start]++;
    for (const [a,b,p] of chapter.p) {
      const lines = chapter.g.slice(a-1,b).join('').split('\n');
      assert.ok(lines.every(line=>line.length), 'Empty row at page '+p);
      rows[p] += lines.length;
    }
  }
  for (let n=1;n<=604;n++) assert.equal(rows[n],n<=2?8:15,'Page '+n);
  assert.equal(QCF_DATA[64].bannerPage,555);
});


test('1441 AH Hafs text, page fonts, headings, lines and timed word positions agree', () => {
  const {QCF_DATA, QCF1441, HAFS_WORDS} = vm.runInNewContext(
    source('qcf-data.js') + '\n' + source('qcf4-data.js') + source('hafs-words.js') + '\nwindow', {window:{}});
  const groups = new Set(QCF1441.fonts.slice(1));
  assert.equal(groups.size,47);
  const fonts = [...groups].map(name => 'qcf4/'+name+'_W.woff2');
  fonts.push('qcf4/QCF4_QBSML.woff2');
  for (const file of fonts) {
    const data = readFileSync(__dirname+'/fonts/'+file);
    assert.equal(data.toString('ascii',0,4),'wOF2');
    assert.equal(data.readUInt32BE(8),data.length);
  }
  const rows = Array(605).fill(0);
  for (const [n,ref] of Object.entries(QCF_DATA)) {
    const entry = QCF1441.surahs[n];
    assert.ok(entry.title);
    assert.equal(entry.g.length,ref.g.length);
    for (const [start,end,page] of ref.p) {
      assert.ok(QCF1441.fonts[page]);
      if (start === 1) rows[page] += n==='1'||n==='9' ? 1 : 2;
      const lines = entry.g.slice(start-1,end).join('').split('\n');
      assert.ok(lines.every(line=>line.length));
      rows[page] += lines.length;
    }
    const count = (e,i) => e.g[i].replace(/\s/g,'').length - (e.extra?.[i+1]?.length || 0);
    assert.equal(HAFS_WORDS[n].length,entry.g.length);
    entry.g.forEach((_,i)=>{
      const key = n+':'+(i+1);
      assert.equal(count(entry,i),count(ref,i),key);
      assert.equal(HAFS_WORDS[n][i].length,count(entry,i)-1,key);
      assert.ok(HAFS_WORDS[n][i].every(word=>/[ء-غف-يٱ]/.test(word)),key);
    });
  }
  for(let p=1;p<=604;p++) assert.equal(rows[p],p<=2?8:15,'1441 AH page '+p);
});


test('Saad al-Ghamdi r1 timings cover Hafs word positions and page starts', {
  skip: !process.env.LIVE_QURAN
}, async t => {
  const {HAFS_WORDS,QCF_DATA} = vm.runInNewContext(
    source('hafs-words.js') + source('qcf-data.js') + '\nwindow', {window:{}});
  const api = client(fetch);
  const recording = {id:'saad-ghamdi/r1'};
  const missing = [];
  let chapter = 0, occurrences = 0;
  await Promise.all(Array.from({length:2},async () => {
    while (chapter < 114) {
      const n = ++chapter;
      const [ayahs,{rows,counts,edition}] = await Promise.all(
        ['ayah','word'].map(kind=>api.timings(recording,n,kind,AbortSignal.timeout(30000))));
      assert.equal(edition,'hafs');
      const seen = new Set();
      for (const row of rows) {
        const {ayah,word,timestamp_from:start,timestamp_to:end} = row;
        assert.ok(HAFS_WORDS[n][ayah-1]?.[word-1]);
        assert.ok(api.at(rows,start).includes(row));
        assert.ok(!api.at(rows,end).includes(row));
        assert.ok(api.at(ayahs,start).some(a=>a.ayah===ayah && a.timestamp_to>=end));
        assert.ok(api.nextChange(rows,start)<=end);
        seen.add(ayah+':'+word);
      }
      occurrences += rows.length;
      HAFS_WORDS[n].forEach((words,i)=>{
        assert.equal(counts.get(i+1),words.length);
        words.forEach((_,j)=>{
          if (!seen.has((i+1)+':'+(j+1))) missing.push([n,i+1,j+1].join(':'));
        });
      });
      for (const [a] of QCF_DATA[n].p) {
        const first = rows.find(row=>row.ayah===a);
        assert.ok(first);
        assert.equal(api.at(ayahs,first.timestamp_from)[0].ayah,a);
      }
    }
  }));
  t.diagnostic(occurrences+' word intervals. Missing positions: '+missing.join(', '));
  // The source currently omits the first word of 40:42. Accept an upstream correction.
  assert.deepEqual(missing.filter(position=>position!=='40:42:1'),[]);
});

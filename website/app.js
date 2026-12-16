(() => {
  'use strict';
  const repo = 'JIGNESH01-ai/Infinity-launcher';
  const api = `https://api.github.com/repos/${repo}/releases`;
  const $ = id => document.getElementById(id);
  const count = n => new Intl.NumberFormat('en').format(n);
  const formatSize = bytes => bytes >= 1048576
    ? `${(bytes / 1048576).toFixed(1)} MB`
    : `${(bytes / 1024).toFixed(0)} KB`;
  const isApk = a => /\.apk$/i.test(a.name);
  const is32 = a => /-32bit\.apk$/i.test(a.name);
  const is64 = a => /-64bit\.apk$/i.test(a.name);
  const isUniversal = a => /-universal\.apk$/i.test(a.name);
  const isSourceZip = a => /(?:source|src).*\.zip$/i.test(a.name);
  const isSourceTar = a => /(?:source|src).*\.tar\.gz$/i.test(a.name);
  const downloads = (assets, predicate = () => true) => assets.filter(predicate).reduce((sum, a) => sum + (Number.isSafeInteger(a.download_count) ? a.download_count : 0), 0);
  async function load() {
    const releases = [];
    for (let page = 1; page <= 100; page++) {
      const response = await fetch(`${api}?per_page=100&page=${page}`, { headers: { Accept: 'application/vnd.github+json' } });
      if (!response.ok) throw new Error(`GitHub API returned ${response.status}`);
      const batch = await response.json();
      if (!Array.isArray(batch)) throw new Error('Invalid response from GitHub');
      releases.push(...batch.filter(r => !r.draft));
      if (batch.length < 100) break;
      if (page === 100) throw new Error('Too many releases to calculate a complete total');
    }
    releases.sort((a, b) => Date.parse(b.published_at) - Date.parse(a.published_at));
    const all = releases.flatMap(r => Array.isArray(r.assets) ? r.assets : []);
    $('apk-count').textContent = count(downloads(all, isApk));
    for (const [predicate, id] of [[is32, '32'], [is64, '64'], [isUniversal, 'universal']]) {
      const stats = count(downloads(all, predicate));
      $('apk-count-' + id).textContent = stats;
    }
    $('zip-count').textContent = count(downloads(all, isSourceZip));
    $('tar-count').textContent = count(downloads(all, isSourceTar));
    $('total-count').textContent = count(downloads(all));
    $('stats-status').textContent = 'Live GitHub Release asset counts · fetched on page load.';
    const list = $('release-list');
    list.replaceChildren();
    if (!releases.length) {
      list.textContent = 'No public releases yet.';
      $('release-date').textContent = 'No public release yet';
      return;
    }
    // Prefer the newest stable release for downloads while retaining public
    // prereleases in the history and aggregate asset counts.
    const latest = releases.find(r => !r.prerelease) || releases[0];
    const version = latest.tag_name;
    $('hero-version').textContent = version.toUpperCase();
    $('release-version').textContent = version.toUpperCase();
    $('changelog-link').href = `https://github.com/${repo}/blob/${encodeURIComponent(version)}/CHANGELOG.md`;
    $('readme-build-link').href = `https://github.com/${repo}/blob/${encodeURIComponent(version)}/README.md#building-from-source`;
    $('release-date').textContent = `Released ${new Date(latest.published_at).toLocaleDateString('en', {year:'numeric',month:'long',day:'numeric',timeZone:'UTC'})} UTC`;
    const assets = Array.isArray(latest.assets) ? latest.assets : [];
    const links = [
      [is32, ['apk-32']],
      [is64, ['apk-64', 'hero-apk']],
      [isUniversal, ['apk-universal']],
      [isSourceZip, ['source-zip']],
      [isSourceTar, ['source-tar']]
    ];
    for (const [predicate, ids] of links) {
      const asset = assets.find(predicate);
      if (!asset || !/^https:\/\/github\.com\//.test(asset.browser_download_url)) continue;
      for (const id of ids) {
        const el = $(id);
        if (el) el.href = asset.browser_download_url;
      }
      const sizeId = predicate === is32 ? 'apk-size-32' : predicate === is64 ? 'apk-size-64' : predicate === isUniversal ? 'apk-size-universal' : null;
      if (sizeId) {
        const digest = String(asset.digest || '').replace(/^sha256:/, '');
        $(sizeId).textContent = digest
          ? `${formatSize(asset.size)} · sha256 ${digest.slice(0, 12)}…`
          : `${formatSize(asset.size)}`;
      }
    }
    releases.forEach(r => {
      const item = document.createElement('div'); item.className = 'release-item';
      const group = document.createElement('div');
      const link = document.createElement('a'); link.href = `https://github.com/${repo}/releases/tag/${encodeURIComponent(r.tag_name)}`; link.textContent = r.name || r.tag_name;
      const date = document.createElement('small'); date.textContent = new Date(r.published_at).toLocaleDateString('en', {year:'numeric',month:'short',day:'numeric',timeZone:'UTC'});
      group.append(link, date);
      const total = document.createElement('span'); total.className = 'release-total'; total.textContent = `${count(downloads(Array.isArray(r.assets) ? r.assets : []))} asset downloads ↗`;
      item.append(group, total); list.append(item);
    });
  }
  load().catch(() => {
    $('stats-status').textContent = 'GitHub statistics are temporarily unavailable (the public API may be rate-limited). Refresh later or view releases on GitHub.';
    $('release-date').textContent = 'See GitHub for the latest release';
    $('release-list').textContent = 'Release history is temporarily unavailable. Use the All releases link above.';
  });
})();

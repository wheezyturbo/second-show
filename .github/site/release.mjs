// Gives the website a real download button once there is a release with an app in it. Until then the page stays as written.
// Usage: node release.mjs site/index.html release.json, where release.json is GitHub's answer for the latest release.
import { readFileSync, writeFileSync } from 'node:fs'

const [page, answer] = process.argv.slice(2)
const release = JSON.parse(readFileSync(answer, 'utf8') || '{}')
const app = release.assets?.find(a => /arm64.*\.apk$/i.test(a.name)) ?? release.assets?.find(a => a.name.endsWith('.apk'))
const safe = s => String(s).replace(/[&<>"]/g, c => ({ '&': '&amp;', '<': '&lt;', '>': '&gt;', '"': '&quot;' })[c])

if (!app) console.log('No release with an app yet, so the page keeps its build instructions.')
else {
  const html = readFileSync(page, 'utf8'), block = /<!-- release:[\s\S]*?<!-- \/release -->/
  if (!block.test(html)) throw Error('The release block is missing from ' + page)
  writeFileSync(page, html.replace(/<!-- until-release -->[\s\S]*?<!-- \/until-release -->/, '').replace(block, () => `<p class="big">Version ${safe(release.tag_name.replace(/^v/, ''))} is here. Download it on your phone and open the file. Android will ask whether your browser may install apps.</p>
    <p class="links"><a class="tag" href="${safe(app.browser_download_url)}">Download, ${Math.round(app.size / 1e6)} MB</a><a class="tag plain" href="${safe(release.html_url)}">What’s in it</a></p>`))
  console.log('Download button points to', app.name)
}

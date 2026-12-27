// Turns the paper films of the website into real video files, for screenshots. Usage: node film.mjs OUT
// Needs ffmpeg, and @resvg/resvg-js in the folder it is started from.
import { spawn, execFileSync } from 'node:child_process'
import { mkdirSync, writeFileSync } from 'node:fs'
import { createRequire } from 'node:module'
import { availableParallelism } from 'node:os'
import { join } from 'node:path'
import { films, still } from '../../site/film.js'

const { Resvg } = createRequire(join(process.cwd(), 'x.js'))('@resvg/resvg-js')
const out = process.argv[2], FPS = 12, W = 1280, H = 720
const list = [
  ['boat', 'Short films/The.Paper.Boat.2026.720p.mkv'], ['balloon', 'Short films/Slow.Balloon.2026.720p.mkv'],
  ['train1', 'Night Train/Night.Train.S01E01.720p.mkv'], ['train2', 'Night Train/Night.Train.S01E02.720p.mkv'], ['train3', 'Night Train/Night.Train.S01E03.720p.mkv'],
]

if (process.argv.length > 3) { // one stretch of one film: node film.mjs OUT boat FROM TO FILE
  const [name, from, to, file] = process.argv.slice(3)
  const ff = spawn('ffmpeg', ['-v', 'error', '-y', '-f', 'rawvideo', '-pix_fmt', 'rgba', '-s', `${W}x${H}`, '-r', FPS, '-i', '-', '-c:v', 'libx264', '-preset', 'veryfast', '-crf', '18', '-g', FPS, '-pix_fmt', 'yuv420p', '-f', 'mpegts', file], { stdio: ['pipe', 'inherit', 'inherit'] })
  for (let i = +from; i < +to; i++) {
    const frame = new Resvg(still(films[name], i / FPS), { fitTo: { mode: 'width', value: W } }).render().pixels
    if (!ff.stdin.write(frame)) await new Promise(go => ff.stdin.once('drain', go))
  }
  ff.stdin.end()
  await new Promise(go => ff.on('close', go))
} else {
  const srt = [[4, 12, 'Off we go, then.'], [54, 63, 'Something large is coming up on the right.'], [64, 74, 'Mind the mast!'], [104, 124, 'It wasn’t in the forecast.'], [160, 178, 'Home before the second show.']]
  const time = s => new Date(s * 1000).toISOString().slice(11, 23).replace('.', ',')
  mkdirSync('work', { recursive: true })
  writeFileSync('work/boat.srt', srt.map(([a, b, words], i) => `${i + 1}\n${time(a)} --> ${time(b)}\n${words}\n`).join('\n'))
  writeFileSync('work/boat.txt', ';FFMETADATA1\n' + films.boat.chapters.map(([s, name], i, all) => `[CHAPTER]\nTIMEBASE=1/1\nSTART=${s}\nEND=${all[i + 1]?.[0] ?? films.boat.length}\ntitle=${name}\n`).join(''))
  const jobs = []
  for (const [name] of list) for (let a = 0, n = films[name].length * FPS; a < n; a += FPS * 15) jobs.push([name, a, Math.min(n, a + FPS * 15), `work/${name}-${String(a).padStart(5, '0')}.ts`])
  const files = Object.fromEntries(list.map(([n]) => [n, jobs.filter(j => j[0] === n).map(j => j[3])]))
  await Promise.all(Array.from({ length: availableParallelism() }, async () => {
    for (let j; (j = jobs.shift());) await new Promise((go, no) => spawn(process.execPath, [process.argv[1], out, ...j], { stdio: 'inherit' }).on('close', c => c ? no(Error(j.join(' '))) : go()))
  }))
  for (const [name, file] of list) {
    const to = join(out, file), L = films[name].length, tone = f => ['-f', 'lavfi', '-i', `sine=${f}:r=48000:d=${L},volume=0.05`]
    mkdirSync(join(to, '..'), { recursive: true })
    const more = name === 'boat'
    execFileSync('ffmpeg', ['-v', 'error', '-y', '-i', 'concat:' + files[name].join('|'), ...tone(220), ...(more ? [...tone(330), '-i', 'work/boat.srt', '-i', 'work/boat.txt', '-map', '0:v', '-map', '1:a', '-map', '2:a', '-map', '3:s', '-map_metadata', '4', '-c:s', 'srt', '-metadata:s:a:0', 'language=eng', '-metadata:s:a:1', 'language=mal', '-metadata:s:s:0', 'language=eng', '-disposition:s:0', 'default'] : []), '-c:v', 'copy', '-c:a', 'aac', '-ac', '2', to])
    console.log(file)
  }
}

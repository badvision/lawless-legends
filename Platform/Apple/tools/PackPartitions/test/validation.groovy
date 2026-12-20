// Run via validation.py in an isolated working directory.
import groovy.xml.XmlParser
import javax.sound.midi.*

def loader = new GroovyClassLoader(this.class.classLoader)
def packer = loader.parseClass(new File(args[0]))
def p = packer.newInstance()
def wide = (1..20).collect { [true] * 44 }
assert p.calcMapExtent(wide) == [44,20,2,1]
assert p.calcMapExtent(wide.transpose())[0..1] == [20,44]
assert p.calcMapExtent([[1,1],[1,null]])[0..1] == [1,1]
def mod = loader.loadClass(packer.name + '$ScriptModule').newInstance(p)
def ast = { s -> new XmlParser().parseText(s) }
def num = { n -> """<block type="math_number"><field name="NUM">$n</field></block>""" }
def op = { a, name, b -> """<block type="math_arithmetic"><field name="OP">$name</field>
    <value name="A">$a</value><value name="B">$b</value></block>""" }
def buf = new StringWriter()
mod.out = new PrintWriter(buf)
mod.packExpr(ast(op(num(8), 'MINUS', op(num(4), 'MINUS', num(1)))))
assert buf.toString() == '(8 - (4 - 1))'

def stamp = new GregorianCalendar(2026, 9, 1, 12, 0).timeInMillis
p.cache.engineStamp = [hash:stamp]
p.cache.scenarioStamp = [hash:stamp]
new File('build/root').mkdirs()
def fill = { count, story ->
    def q = packer.newInstance()
    q.coreSize = 512
    q.cache = p.cache
    q.code.resourceIndex = [num:1]
    q.reportWriter = new PrintWriter(new StringWriter())
    q.resourceDeps[['map','<root>']] = []
    q.resourceDeps[['map','<second>']] = []
    (1..count).each { n ->
        def name = "area$n".toString()
        q.allMaps << [name:name, order:n]
        q.maps2D[name] = [num:n, width:22, height:23, buf:[len:512, data:new byte[512], compressed:false]]
        q.addResourceDep('map', name, 'map2D', name)
        (1..4).each { i ->
            def id = (n-1)*4 + i
            def asset = "asset$id".toString()
            q.textures[asset] = [num:id, buf:[len:20000, data:new byte[20000], compressed:false]]
            q.addResourceDep('map', name, 'texture', asset)
        }
    }
    if (story) q.stories['story'] = [num:1, text:'A short story.']
    q.fillAllDisks()
}
fill(7, true)
fill(8, false)
[8:'Stories', 9:'area9'].each { n, problem ->
    try {
        fill(n, true)
        assert false
    } catch (AssertionError ex) {
        assert ex.message.contains(problem)
    }
}
def drum = new Sequence(Sequence.PPQ, 480)
def channel = drum.createTrack()
channel.add(new MidiEvent(new ShortMessage(ShortMessage.NOTE_ON, 9, 36, 80), 0))
channel.add(new MidiEvent(new ShortMessage(ShortMessage.NOTE_ON, 0, 60, 80), 480))
def song = new File('drum.mid')
MidiSystem.write(drum, 1, song)
p.packSong(song)
def events = p.songs[song.name].buf
assert !events.compressed
assert events.data.collect { it & 255 } == [0,100,142,0,100,14,9,192,14,0,0,0]

def flags = ast('''<gameData xmlns="outlaw"><global>
<sheets><sheet name="Flags"><rows>
<row name="Ready" number="0"/><row name="ready" number="7"/>
</rows></sheet></sheets>
<scripts><script><block type="interaction_get_flag"><field name="NAME">Ready</field>
</block></script></scripts></global></gameData>''')
p.reportWriter = new PrintWriter(new StringWriter())
try {
    p.numberGameFlags(flags)
    assert false
} catch (Exception ex) {
    assert ex.message.contains('rows 1 and 2')
}
flags.global.sheets.sheet.rows[0].remove(flags.global.sheets.sheet.rows.row[1])
p.numberGameFlags(flags)
assert p.gameFlags == [ready:0]
println 'Packer validation passed'

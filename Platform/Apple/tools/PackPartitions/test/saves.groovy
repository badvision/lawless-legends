// Run via saves.py in an isolated working directory.
import a2copy.A2Copy
def packer = new GroovyClassLoader(this.class.classLoader).parseClass(new File(args[0]))
def p = packer.newInstance()
p.buildDir = new File('build').canonicalFile
p.worldFileDir = new File('.').canonicalFile
new File('build/root').mkdirs()
new File('build/src/core/build').mkdirs()
new File('build/src/core/build/LEGENDOS.SYSTEM.sys#2000').bytes = [1,2,3] as byte[]
new File('PROBOOT#800').bytes = [4,5,6] as byte[]
def partition = new File('build/root/game.part.1.bin')
partition.bytes = [7,8,9] as byte[]
p.maps3D = [test:[num:1, width:8, height:253]]
def out = new ByteArrayOutputStream()
p.writeEmptyMarks(out, p.maps3D, 128)
assert out.size() == 255 && (out.toByteArray()[1] & 255) == 255
[254,255].each { n ->
    p.maps3D.test.height = n
    try {
        p.calcAutomapMarksSize()
        assert false
    } catch (AssertionError ex) {
        assert ex.message.contains("payload")
    }
}
p.maps3D.test = [num:1, width:16, height:8]
def first = new File('fixture')
first.mkdir()
p.copyOrCreateSave(first)
def save = new File(first, 'game.1.save.bin')
def data = save.bytes
data[0] = 42
data[0x1204] = 99
save.bytes = data
new File(first, 'game.layout.bin').text = p.marksLayout()
def game = new File('game.2mg')
new File('base_5m.2mg.gz').withInputStream { game.bytes = new java.util.zip.GZIPInputStream(it).bytes }
A2Copy.main(['-put',game.path,'/',first.path] as String[])
def before = game.bytes
def floppy = new File('game1.dsk')
floppy.text = 'keep'
def watcher = new Expando(error: { msg, ctx -> throw new IOException('expected failure') })
def previous = System.out
def previousErr = System.err
def quiet = new PrintStream(OutputStream.nullOutputStream())
new File('broken.xml').text = '<gameData>'
(1..2).each { attempt ->
    try {
        System.setOut(quiet)
        System.setErr(quiet)
        packer.packWorld('broken.xml', watcher)
    } catch (IOException ex) {
        assert ex.message == 'expected failure'
    } finally {
        System.setOut(previous)
        System.setErr(previousErr)
    }
    assert new File('pack_report.txt').text.contains('SAXParseException')
    assert Arrays.equals(game.bytes, before)
    assert floppy.text == 'keep'
}
// Fail after the first floppy replacement to exercise the recovery path.
def staged = new File('stage')
staged.mkdir()
new File(staged,'game.2mg').text = 'replacement'
new File(staged,'game1.dsk').text = 'replacement'
new File('build/previousDisks/game.2mg').mkdirs()
new File('build/previousDisks/game.2mg/block').text = 'force backup failure'
try {
    p.publishImages(staged)
    assert false
} catch (IOException expected) {
    assert floppy.text == 'keep'
    assert Arrays.equals(game.bytes, before)
}
new File('build/previousDisks/game.2mg').deleteDir()
partition.bytes = [7,8,9] as byte[]
p.buildImages()
def extract = { name ->
    A2Copy.main(['-get',game.path,'/',name] as String[])
    new File(name, 'game.1.save.bin#0')
}
assert Arrays.equals(extract('same').bytes, data)
assert Arrays.equals(new File('build/previousDisks/game.2mg').bytes, before)
assert floppy.length() == 143360
// Rebuild immediately with the same layout and no intervening cleanup.
p.buildImages()
assert Arrays.equals(extract("again").bytes, data)
p.maps3D.test = [num:1, width:8, height:16]
assert !p.isValidSaveMarks(extract('changed'))
p.buildImages()
def cleared = extract('reset').bytes
assert cleared[0] == 42 && cleared[0x1204] == 0
println 'Save rebuild tests passed'

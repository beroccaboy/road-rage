#!/usr/bin/env python3
"""Prints the Android API level a native library was built for (RR-019).

The level is the first 4 bytes (little-endian) of the description of the note named
"Android", type 1, in the ELF section .note.android.ident. This reads the ELF file itself
rather than readelf's text, and refuses anything it can't read with certainty: a file that
isn't a little-endian ELF, a missing or cut section, a note whose sizes run past the section,
a description shorter than 4 bytes, or more than one Android ident note with different levels.
The last note in the section may leave out its final alignment padding (up to 3 bytes), as some
linkers do; its name and description must still be whole.

Usage: elf_android_api.py LIB.so      -> prints the level, exits 0
       exits 1 with a reason on stderr when the level can't be read with certainty.
Standard library only.
"""
import struct
import sys

NOTE_SECTION = b".note.android.ident"
NT_ANDROID_IDENT = 1


class NoteError(Exception):
    pass


def _align4(n):
    return (n + 3) & ~3


def _sections(data):
    if len(data) < 16 or data[:4] != b"\x7fELF":
        raise NoteError("not an ELF file")
    cls, endian = data[4], data[5]
    if endian != 1:
        raise NoteError("not little-endian")
    if cls == 2:
        head, ent = "<16sHHIQQQIHHHHHH", "<IIQQQQIIQQ"
    elif cls == 1:
        head, ent = "<16sHHIIIIIHHHHHH", "<IIIIIIIIII"
    else:
        raise NoteError("unknown ELF class")
    if len(data) < struct.calcsize(head):
        raise NoteError("ELF header cut short")
    h = struct.unpack_from(head, data, 0)
    shoff, shentsize, shnum, shstrndx = h[6], h[11], h[12], h[13]
    if shoff == 0 or shnum == 0:
        raise NoteError("no section headers")
    if shentsize < struct.calcsize(ent) or shoff + shnum * shentsize > len(data):
        raise NoteError("section headers run past the file")
    secs = []
    for i in range(shnum):
        s = struct.unpack_from(ent, data, shoff + i * shentsize)
        name, stype, offset, size = s[0], s[1], s[4], s[5]
        secs.append((name, stype, offset, size))
    if shstrndx >= shnum:
        raise NoteError("bad section name table index")
    _, _, stroff, strsize = secs[shstrndx]
    if stroff + strsize > len(data):
        raise NoteError("section name table runs past the file")
    strtab = data[stroff:stroff + strsize]
    out = []
    for name, stype, offset, size in secs:
        if name >= len(strtab):
            raise NoteError("section name out of range")
        end = strtab.find(b"\0", name)
        out.append((strtab[name:end if end >= 0 else len(strtab)], stype, offset, size))
    return out


def android_api(data):
    found = [s for s in _sections(data) if s[0] == NOTE_SECTION]
    if not found:
        raise NoteError("no .note.android.ident section")
    if len(found) > 1:
        raise NoteError("more than one .note.android.ident section")
    _, stype, offset, size = found[0]
    if stype == 8:  # SHT_NOBITS: no bytes in the file
        raise NoteError("ident section has no contents")
    if offset + size > len(data):
        raise NoteError("ident section runs past the file")
    sec = data[offset:offset + size]
    levels = []
    pos = 0
    while pos < len(sec):
        if pos + 12 > len(sec):
            raise NoteError("note header cut short")
        namesz, descsz, ntype = struct.unpack_from("<III", sec, pos)
        name_at = pos + 12
        desc_at = name_at + _align4(namesz)
        nxt = desc_at + _align4(descsz)
        if desc_at + descsz > len(sec) or nxt > len(sec) + 3:
            raise NoteError("note runs past the section")
        name = sec[name_at:name_at + namesz]
        if name == b"Android\0" and ntype == NT_ANDROID_IDENT:
            if descsz < 4:
                raise NoteError("Android ident note shorter than 4 bytes")
            levels.append(struct.unpack_from("<I", sec, desc_at)[0])
        pos = nxt
    if not levels:
        raise NoteError("no Android ident note")
    if len(set(levels)) > 1:
        raise NoteError("Android ident notes disagree: " + ", ".join(map(str, levels)))
    if levels[0] == 0:
        raise NoteError("Android ident note gives API 0")
    return levels[0]


def main(argv):
    if len(argv) != 2:
        print(__doc__.strip().splitlines()[-3], file=sys.stderr)
        return 2
    try:
        with open(argv[1], "rb") as f:
            print(android_api(f.read()))
        return 0
    except (OSError, NoteError) as e:
        print("%s: %s" % (argv[1], e), file=sys.stderr)
        return 1


if __name__ == "__main__":
    sys.exit(main(sys.argv))

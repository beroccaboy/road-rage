#!/usr/bin/env python3
"""Tests for elf_android_api.py on small made-up ELF files (RR-019). Standard library only."""
import os
import struct
import sys

sys.path.insert(0, os.path.dirname(os.path.abspath(__file__)))
from elf_android_api import NoteError, android_api  # noqa: E402

passed = failed = 0


def check(ok, what):
    global passed, failed
    if ok:
        passed += 1
    else:
        failed += 1
        print("FAIL: " + what)


def note(name, desc, ntype=1):
    pad = lambda b: b + b"\0" * ((4 - len(b) % 4) % 4)
    return struct.pack("<III", len(name), len(desc), ntype) + pad(name) + pad(desc)


def android(level, extra=b""):
    return note(b"Android\0", struct.pack("<I", level) + extra)


def elf64(sections, cls=2, endian=1):
    """sections: list of (name, type, bytes). Builds header, contents, name table, section headers."""
    names = b"\0"
    entries = []
    for n, _, _ in sections + [(b".shstrtab", 3, None)]:
        entries.append(len(names))
        names += n + b"\0"
    body = b""
    offs = []
    hdr_size = 64
    for _, _, data in sections:
        offs.append(hdr_size + len(body))
        body += data
    str_off = hdr_size + len(body)
    body += names
    shoff = hdr_size + len(body)
    sh = struct.pack("<IIQQQQIIQQ", 0, 0, 0, 0, 0, 0, 0, 0, 0, 0)
    for i, (_, t, data) in enumerate(sections):
        sh += struct.pack("<IIQQQQIIQQ", entries[i], t, 0, 0, offs[i], len(data), 0, 0, 4, 0)
    sh += struct.pack("<IIQQQQIIQQ", entries[-1], 3, 0, 0, str_off, len(names), 0, 0, 1, 0)
    shnum = len(sections) + 2
    ident = b"\x7fELF" + bytes([cls, endian, 1]) + b"\0" * 9
    head = struct.pack("<16sHHIQQQIHHHHHH", ident, 3, 183, 1, 0, 0, shoff, 0, 64, 56, 0, 64, shnum, shnum - 1)
    return head + body + sh


def level(data):
    try:
        return android_api(data)
    except NoteError as e:
        return "error: " + str(e)


ID = b".note.android.ident"

check(level(elf64([(ID, 7, android(26))])) == 26, "one good note reads API 26")
check(level(elf64([(ID, 7, android(26, b"r27c\0\0\0\0"))])) == 26, "a longer description still reads its first 4 bytes")
check(level(elf64([(b".note.gnu.build-id", 7, note(b"GNU\0", b"\x01" * 20, 3)), (ID, 7, android(24))])) == 24,
      "other note sections are ignored")
check(level(elf64([(ID, 7, note(b"GNU\0", b"\x01" * 8, 3) + android(23))])) == 23,
      "another owner's note before it is skipped")
check(level(elf64([(ID, 7, android(26) + android(26))])) == 26, "two notes that agree are fine")
check(str(level(elf64([(ID, 7, android(26) + android(30))]))).startswith("error: Android ident notes disagree"),
      "two notes that disagree are refused")
check(str(level(elf64([(ID, 7, note(b"Android\0", b"\x1a\0"))]))).startswith("error: Android ident note shorter"),
      "a 2-byte description is refused")
check(str(level(elf64([(ID, 7, android(26)[:-2])]))).startswith("error: note runs past"),
      "a cut note is refused")
check(str(level(elf64([(ID, 7, android(26)[:8])]))).startswith("error: note header cut short"),
      "a cut note header is refused")
check(str(level(elf64([(ID, 7, note(b"Android\0", struct.pack("<I", 26), 2))]))).startswith("error: no Android ident note"),
      "the wrong note type is not taken")
check(str(level(elf64([(ID, 7, note(b"Androidx", struct.pack("<I", 26)))]))).startswith("error: no Android ident note"),
      "the wrong owner name is not taken")
check(str(level(elf64([(b".note.other", 7, android(26))]))).startswith("error: no .note.android.ident"),
      "the note in the wrong section is not taken")
check(str(level(elf64([(ID, 7, android(26)), (ID, 7, android(26))]))).startswith("error: more than one"),
      "two ident sections are refused")
check(str(level(elf64([(ID, 7, android(0))]))).startswith("error: Android ident note gives API 0"), "API 0 is refused")
check(str(level(elf64([(ID, 7, android(26))], endian=2))).startswith("error: not little-endian"), "big-endian is refused")
check(str(level(b"not an elf")).startswith("error: not an ELF"), "a non-ELF file is refused")
good = elf64([(ID, 7, android(26))])
check(str(level(good[:len(good) - 40])).startswith("error: section headers run past"), "a cut file is refused")

print("%d passed, %d failed" % (passed, failed))
sys.exit(1 if failed else 0)

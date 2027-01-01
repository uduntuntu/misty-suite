#!/usr/bin/env python3
"""Reproduce the Dakshina Gujarati wordlist; not a runtime dependency."""
import hashlib
from pathlib import Path
import unicodedata
import urllib.request

URL = "https://storage.googleapis.com/gresearch/dakshina/dakshina_dataset_v1.0.tar?generation=1590618303711280"
TOTAL = 2008340480
PARTS = (
    ("train", 252745216, 3422185, "6ba1142bff6b0d90d757ed43c20170e09b87ff6a7c4b263e151c596c0d41124d", 25000),
    ("test", 256167936, 330165, "c13ca9d2f41703d4b9d4556a355e96c7484c04b0c535c1164181861c6c03ff40", 2500),
    ("dev", 256498688, 331434, "10c62979c62f9cb82d2e60b5b8e6560b6235c17c111fc3374b03c7c7cc57b8c8", 2500),
)
BASE = ((0xA85, 0xA8D), (0xA8F, 0xA91), (0xA93, 0xAA8), (0xAAA, 0xAB0),
        (0xAB2, 0xAB3), (0xAB5, 0xAB9), (0xAE0, 0xAE1), (0xAF9, 0xAF9))
MARKS = ((0xA81, 0xA83), (0xABC, 0xABC), (0xABE, 0xAC5), (0xAC7, 0xAC9),
         (0xACB, 0xACD), (0xAE2, 0xAE3))


def require(condition, message):
    if not condition:
        raise ValueError(message)


def allowed(char, ranges):
    return any(lo <= ord(char) <= hi for lo, hi in ranges)


def main():
    words = set()
    for name, offset, length, sha256, count in PARTS:
        end = offset + length - 1
        request = urllib.request.Request(URL, headers={"Range": f"bytes={offset}-{end}"})
        with urllib.request.urlopen(request, timeout=60) as response:
            require(response.status == 206 and response.headers["Content-Range"] == f"bytes {offset}-{end}/{TOTAL}", f"Unexpected range: {name}")
            data = response.read(length + 1)
        require(len(data) == length and hashlib.sha256(data).hexdigest() == sha256, f"Input digest mismatch: {name}")
        member = set()
        for line in data.decode("utf-8").splitlines():
            native, _, frequency = line.split("\t")
            require(frequency.isdecimal(), f"Invalid source row: {name}")
            member.add(native)
        require(len(member) == count and words.isdisjoint(member), f"Unexpected source types: {name}")
        words.update(member)
    require(len(words) == 30000, "Unexpected native type count")
    accepted = sorted(word for word in words if 1 <= len(word) <= 255
                      and unicodedata.normalize("NFC", word) == word
                      and allowed(word[0], BASE)
                      and all(allowed(c, BASE + MARKS) for c in word))
    require(len(accepted) == 29999, "Unexpected accepted type count")
    data = ("\n".join(accepted) + "\n").encode("utf-8")
    require(len(data) == 605396 and hashlib.sha256(data).hexdigest() == "a5acab9c999754b7bb52b9b18e13dad8069fa0254c4c87e39b85251fa0a94589", "Output SHA-256 mismatch")
    require(hashlib.sha3_512(data).hexdigest() == "18bf804c127b59ad1b11fcef41d07582730a8ba08273c091bc82008a11f986626b82a108abddae6783e806f6ba57af46d9e7faaef2453958c86f1f62f55ff86b", "Output SHA3-512 mismatch")
    path = Path(__file__).with_name("gu.txt")
    if path.exists():
        require(path.read_bytes() == data, "Existing wordlist differs; refusing to overwrite")
    else:
        path.write_bytes(data)
    print("Dakshina Gujarati: 29,999 verified native surface forms, 605,396 bytes")


if __name__ == "__main__":
    main()

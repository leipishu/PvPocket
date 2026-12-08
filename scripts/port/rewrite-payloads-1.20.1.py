#!/usr/bin/env python3
"""Rewrite the 1.20.1 payload classes from StreamCodec to PvCodec, once.

Part of the legacy bootstrap. The payloads in legacy/1.20.1/src were seeded from the modern tree,
where each one implements CustomPacketPayload and declares a StreamCodec. 1.20.1 has neither, so
each payload becomes:

    public record Foo(int a, String b) implements PvPacket {
        public static final ResourceLocation ID = new ResourceLocation("pvpocket", "foo");
        public static final PvCodec<Foo> CODEC = PvCodec.of(
                (value, buf) -> { buf.writeVarInt(value.a()); buf.writeUtf(value.b()); },
                buf -> new Foo(buf.readVarInt(), buf.readUtf()));

        @Override
        public ResourceLocation id() { return ID; }
    }

The field order is not reinterpreted: `StreamCodec.composite` is read left to right and emitted in
the same order, so the wire format is unchanged from the modern tree.

Three source forms exist and all are handled: composite (25 files), ofMember (4), unit (2).
Nested records with their own codec (PossessPayload, RulesOpenPayload, VoteOpenPayload) are
converted in place, and a field whose codec is `<Nested>.CODEC` is emitted as a nested call.

Usage:
    python scripts/port/rewrite-payloads-1.20.1.py [--dir <network package>]

Exit code: 0 done, 2 a file could not be converted.
"""
import argparse
import os
import re
import sys

# ByteBufCodecs constant -> (write call, read call). Anything not listed must be a nested PvCodec.
PRIMITIVES = {
    "ByteBufCodecs.STRING_UTF8": ("writeUtf", "readUtf"),
    "ByteBufCodecs.VAR_INT": ("writeVarInt", "readVarInt"),
    "ByteBufCodecs.BOOL": ("writeBoolean", "readBoolean"),
    "ByteBufCodecs.FLOAT": ("writeFloat", "readFloat"),
    "ByteBufCodecs.DOUBLE": ("writeDouble", "readDouble"),
    "ByteBufCodecs.LONG": ("writeLong", "readLong"),
    "UUIDUtil.STREAM_CODEC": ("writeUUID", "readUUID"),
}

IMPORT_DROP = [
    "import net.minecraft.network.RegistryFriendlyByteBuf;\n",
    "import net.minecraft.network.codec.StreamCodec;\n",
    "import net.minecraft.network.codec.ByteBufCodecs;\n",
    "import net.minecraft.network.protocol.common.custom.CustomPacketPayload;\n",
    "import net.minecraft.core.UUIDUtil;\n",
]


def match_paren(text, open_index):
    """Index just past the ')' that closes the '(' at open_index."""
    depth = 0
    in_string = False
    escape = False
    for i in range(open_index, len(text)):
        ch = text[i]
        if in_string:
            if escape:
                escape = False
            elif ch == "\\":
                escape = True
            elif ch == '"':
                in_string = False
            continue
        if ch == '"':
            in_string = True
        elif ch == "(":
            depth += 1
        elif ch == ")":
            depth -= 1
            if depth == 0:
                return i + 1
    raise ValueError("unbalanced parentheses")


def split_args(body):
    """Top-level comma split, respecting nested calls and string literals."""
    args = []
    depth = 0
    in_string = False
    escape = False
    current = []
    for ch in body:
        if in_string:
            current.append(ch)
            if escape:
                escape = False
            elif ch == "\\":
                escape = True
            elif ch == '"':
                in_string = False
            continue
        if ch == '"':
            in_string = True
            current.append(ch)
        elif ch in "([{":
            depth += 1
            current.append(ch)
        elif ch in ")]}":
            depth -= 1
            current.append(ch)
        elif ch == "," and depth == 0:
            args.append("".join(current).strip())
            current = []
        else:
            current.append(ch)
    if "".join(current).strip():
        args.append("".join(current).strip())
    return args


def convert_composite(args, indent):
    """Turn (codec, getter, ..., Ctor::new) into the two lambdas."""
    if len(args) < 3 or (len(args) - 1) % 2 != 0:
        raise ValueError("composite needs codec/getter pairs plus a constructor")
    pairs = [(args[i], args[i + 1]) for i in range(0, len(args) - 1, 2)]
    ctor = args[-1]
    if not ctor.endswith("::new"):
        raise ValueError("unsupported constructor reference: %s" % ctor)
    record = ctor[: -len("::new")]

    writes = []
    reads = []
    for codec, getter in pairs:
        if "::" not in getter:
            raise ValueError("unsupported getter: %s" % getter)
        field = getter.split("::")[-1]
        if codec in PRIMITIVES:
            write, read = PRIMITIVES[codec]
            writes.append("buf.%s(value.%s());" % (write, field))
            reads.append("buf.%s()" % read)
        elif codec.endswith(".CODEC"):
            owner = codec[: -len(".CODEC")]
            writes.append("%s.CODEC.encode(value.%s(), buf);" % (owner, field))
            reads.append("%s.CODEC.decode(buf)" % owner)
        else:
            raise ValueError("unknown codec: %s" % codec)

    pad = " " * indent
    write_block = ("\n" + pad + "            ").join(writes)
    read_block = (",\n" + pad + "                ").join(reads)
    return (
        "PvCodec.of(\n"
        "%s        (value, buf) -> {\n"
        "%s            %s\n"
        "%s        },\n"
        "%s        buf -> new %s(\n"
        "%s                %s))\n"
        % (pad, pad, write_block, pad, pad, record, pad, read_block)
    )


def convert_file(path):
    with open(path, encoding="utf-8", newline="") as handle:
        text = handle.read()
    original = text

    for line in IMPORT_DROP:
        text = text.replace(line, "")

    text = text.replace(" implements CustomPacketPayload", " implements PvPacket")

    # `Type<X> ID = new Type<>(EXPR)` -> `ResourceLocation ID = EXPR`. Four payloads spell the
    # wrapper out in full, so normalise that spelling before unwrapping.
    text = text.replace("new CustomPacketPayload.Type<>(", "new Type<>(")
    while "new Type<>(" in text:
        start = text.index("new Type<>(")
        open_index = text.index("(", start)
        end = match_paren(text, open_index)
        inner = text[open_index + 1 : end - 1]
        text = text[:start] + inner + text[end:]

    text = re.sub(r"public static final Type<([A-Za-z0-9_]+)> ID",
                  r"public static final ResourceLocation ID", text)
    # Four payloads spell the type out instead of importing it.
    text = re.sub(r"public static final CustomPacketPayload\.Type<([A-Za-z0-9_]+)> ID",
                  r"public static final ResourceLocation ID", text)

    # `StreamCodec<RegistryFriendlyByteBuf, X> CODEC` -> `PvCodec<X> CODEC`
    text = re.sub(r"StreamCodec<RegistryFriendlyByteBuf, ([A-Za-z0-9_]+)>", r"PvCodec<\1>", text)

    # `StreamCodec.ofMember(a, b)` -> `PvCodec.of(a, b)`
    text = text.replace("StreamCodec.ofMember(", "PvCodec.of(")

    # `StreamCodec.unit(instance)` -> a codec that writes nothing and returns the instance
    while "StreamCodec.unit(" in text:
        start = text.index("StreamCodec.unit(")
        open_index = text.index("(", start)
        end = match_paren(text, open_index)
        inner = text[open_index + 1 : end - 1].strip()
        text = text[:start] + "PvCodec.of((value, buf) -> { }, buf -> %s)" % inner + text[end:]

    # `StreamCodec.composite(...)` -> the two lambdas
    while "StreamCodec.composite(" in text:
        start = text.index("StreamCodec.composite(")
        open_index = text.index("(", start)
        end = match_paren(text, open_index)
        body = text[open_index + 1 : end - 1]
        line_start = text.rfind("\n", 0, start) + 1
        indent = len(text[line_start:start]) - len(text[line_start:start].lstrip())
        replacement = convert_composite(split_args(body), indent)
        text = text[:start] + replacement.rstrip() + text[end:]

    # The type() override becomes id(). The return type is spelled out in some files.
    text = re.sub(
        r"@Override\s*\n\s*public (?:CustomPacketPayload\.)?Type<\? extends CustomPacketPayload> type\(\) \{\s*\n\s*return ID;\s*\n\s*\}",
        "@Override\n    public ResourceLocation id() {\n        return ID;\n    }",
        text,
    )

    if text != original:
        with open(path, "w", encoding="utf-8", newline="") as handle:
            handle.write(text)
        return True
    return False


def main():
    parser = argparse.ArgumentParser()
    repo = os.path.abspath(os.path.join(os.path.dirname(os.path.abspath(__file__)), "..", ".."))
    parser.add_argument("--dir", default=os.path.join(
        repo, "legacy", "1.20.1", "src", "main", "java", "com", "leipishu", "pvpocket", "network"))
    args = parser.parse_args()

    changed = 0
    failed = []
    for name in sorted(os.listdir(args.dir)):
        if not name.endswith("Payload.java"):
            continue
        path = os.path.join(args.dir, name)
        try:
            if convert_file(path):
                changed += 1
        except Exception as error:  # noqa: BLE001 - the message is the report
            failed.append("%s: %s" % (name, error))

    print("[payloads] %d file(s) rewritten, %d failed" % (changed, len(failed)))
    for line in failed:
        print("  ! " + line)
    return 0 if not failed else 2


if __name__ == "__main__":
    sys.exit(main())

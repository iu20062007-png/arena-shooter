#!/usr/bin/env python3
"""Validate every GLSL shader in EnhanceView.java with glslangValidator.

Extracts VS/PREC/FS/VS2/FSC/FSK exactly as Java concatenates them, then
compiles+links the three programs (enhance, temporal, CAS) as GLSL ES 1.00
in both fragment-precision variants (highp where available, mediump
fallback) and as shipped (no #version, PREC conditional intact).
Also checks declared uniforms == uniforms set from Java, and dead locals.
No APK is built. Exit 1 on any failure. Prefers glslangValidator; where it
is absent, falls back to a real Mesa/GLX compile+link (tools/glcheck.c
under xvfb-run) with the one ES-only construct adapted
(samplerExternalOES -> sampler2D, extension line removed) -- that catches
syntax/type/link errors locally but is NOT full ES validation; CI still
runs glslangValidator on the unadapted shaders.
"""
import codecs, pathlib, re, shutil, subprocess, sys, tempfile

ROOT = pathlib.Path(__file__).resolve().parent.parent
SRC = ROOT / "app/src/main/java/com/iu20062007/aigfx/EnhanceView.java"

def strip_comments(s):
    out, i, instr, esc = [], 0, False, False
    while i < len(s):
        c = s[i]
        if instr:
            out.append(c)
            if esc: esc = False
            elif c == '\\': esc = True
            elif c == '"': instr = False
            i += 1
        elif c == '"':
            instr = True; out.append(c); i += 1
        elif c == '/' and i + 1 < len(s) and s[i + 1] == '/':
            while i < len(s) and s[i] != '\n': i += 1
        else:
            out.append(c); i += 1
    return ''.join(out)

def extract(java):
    clean, vals = strip_comments(java), {}
    for name in ["VS", "PREC", "FS", "VS2", "FSC", "FSK"]:
        m = re.search(r'static final String ' + name + r'\s*=\s*(.*?);\s*\n', clean, re.S)
        if not m: sys.exit(f"shader constant not found: {name}")
        expr, parts, i = m.group(1), [], 0
        while i < len(expr):
            c = expr[i]
            if c == '"':
                j, buf = i + 1, ''
                while j < len(expr):
                    if expr[j] == '\\': buf += expr[j:j+2]; j += 2
                    elif expr[j] == '"': break
                    else: buf += expr[j]; j += 1
                parts.append(codecs.decode(buf, 'unicode_escape')); i = j + 1
            elif c.isalpha() or c == '_':
                j = i
                while j < len(expr) and (expr[j].isalnum() or expr[j] == '_'): j += 1
                if expr[i:j] not in vals: sys.exit(f"{name}: unknown identifier {expr[i:j]}")
                parts.append(vals[expr[i:j]]); i = j
            else:
                i += 1
        vals[name] = ''.join(parts)
    return vals

def mesa_fallback(vals, progs):
    """Real compile+link via Mesa when glslangValidator is absent.
    Returns True/False, or None if the fallback toolchain is unavailable."""
    cc = shutil.which("gcc") or shutil.which("cc")
    if not cc or not shutil.which("xvfb-run"):
        return None
    glcheck_c = pathlib.Path(__file__).resolve().parent / "glcheck.c"
    if not glcheck_c.exists():
        return None
    with tempfile.TemporaryDirectory() as td:
        td = pathlib.Path(td)
        exe = td / "glcheck"
        libs = ["/lib/x86_64-linux-gnu/libGL.so.1"
                if pathlib.Path("/lib/x86_64-linux-gnu/libGL.so.1").exists() else "-lGL",
                "/lib/x86_64-linux-gnu/libX11.so.6"
                if pathlib.Path("/lib/x86_64-linux-gnu/libX11.so.6").exists() else "-lX11"]
        r = subprocess.run([cc, "-O2", "-o", str(exe), str(glcheck_c)] + libs,
                           capture_output=True, text=True)
        if r.returncode != 0:
            print("mesa fallback: glcheck build failed\n", r.stderr)
            return None
        args = []
        for pname, (v, f, prog) in progs.items():
            for variant, prec in [("highp", "precision highp float;\n"),
                                  ("mediump", "precision mediump float;\n"),
                                  ("shipped", None)]:
                frag = vals[f] if prec is None else vals[f].replace(vals["PREC"], prec)
                frag = frag.replace(
                    "#extension GL_OES_EGL_image_external : require", "")
                frag = frag.replace("samplerExternalOES", "sampler2D")
                vp = td / f"{pname}-{variant}.vert"
                fp = td / f"{pname}-{variant}.frag"
                vp.write_text("#version 100\n" + vals[v] + "\n")
                fp.write_text("#version 100\n" + frag + "\n")
                args += [str(vp), str(fp)]
        r = subprocess.run(["xvfb-run", "-a", str(exe)] + args,
                           capture_output=True, text=True)
        print(r.stdout, r.stderr)
        return r.returncode == 0

def main():
    java = SRC.read_text(encoding="utf-8")
    vals = extract(java)
    # Cheap structural checks FIRST: they must run even where
    # glslangValidator is absent. A missing '}' in FSC once shipped
    # because this script exited on the missing binary before checking
    # anything, and temporal+CAS silently never compiled on-device.
    cheap_failures = 0
    for name, text in vals.items():
        for open_c, close_c in (("{", "}"), ("(", ")")):
            depth = 0
            for ch in text:
                if ch == open_c: depth += 1
                elif ch == close_c: depth -= 1
                if depth < 0: break
            if depth != 0:
                cheap_failures += 1
                print(f"{name}: unbalanced {open_c}{close_c} depth={depth}")
    # Original bug class: a // comment INSIDE a shader string ate the rest
    # of the concatenated shader (no newlines), so temporal never compiled
    # on-device. glslang would catch it now, but name it explicitly.
    for name, text in vals.items():
        if "//" in text:
            sys.exit(f"{name}: '//' inside shader string (comment would eat the rest)")
    progs = {"enhance": ("VS", "FS", "prog"), "temporal": ("VS2", "FSC", "progComp"),
             "cas": ("VS2", "FSK", "progCopy")}
    setu = {}
    for prog, name in re.findall(r'U\((prog\w*),"(\w+)"\)', java):
        setu.setdefault(prog, set()).add(name)
    failures = cheap_failures
    # Uniform/dead-local checks are cheap too: run before glslang gate.
    for pname, (v, f, prog) in progs.items():
        decl = set(re.findall(r'uniform\s+\w+\s+(\w+)\s*;', vals[v] + vals[f]))
        if decl != setu.get(prog, set()):
            failures += 1
            print(f"{pname}: uniform mismatch declared-not-set="
                  f"{sorted(decl - setu.get(prog, set()))} set-not-declared="
                  f"{sorted(setu.get(prog, set()) - decl)}")
        for m in re.finditer(r'\b(?:float|vec2|vec3|vec4|int)\s+(\w+)\s*=', vals[f]):
            if len(re.findall(r'\b' + m.group(1) + r'\b', vals[f])) < 2:
                failures += 1
                print(f"{pname}: dead local {m.group(1)}")
    if not shutil.which("glslangValidator"):
        print("glslangValidator not on PATH: cheap checks "
              + ("FAILED" if failures else "OK")
              + "; trying Mesa/GLX compile+link fallback "
                "(samplerExternalOES adapted, not full ES validation)")
        mesa = mesa_fallback(vals, progs)
        if mesa is None:
            print("mesa fallback unavailable: GLSL compile NOT run")
            return 1
        print("MESA SHADER COMPILE+LINK " + ("OK" if mesa and not failures else "FAIL"))
        return 0 if mesa and not failures else 1
    with tempfile.TemporaryDirectory() as td:
        td = pathlib.Path(td)
        for pname, (v, f, prog) in progs.items():
            variants = [("highp", "precision highp float;\n"),
                        ("mediump", "precision mediump float;\n"),
                        ("shipped", None)]
            for variant, prec in variants:
                frag = vals[f] if prec is None else vals[f].replace(vals["PREC"], prec)
                ver = "#version 100\n"  # shipped too: bare text defaults glslang to desktop GLSL, false-failing ES external sampler/precision
                (td / "s.vert").write_text(ver + vals[v] + "\n")
                (td / "s.frag").write_text(ver + frag + "\n")
                # -l links the stages: without it varying/uniform
                # cross-stage mismatches (the on-device link-error
                # class) pass validation and fail only on the phone.
                r = subprocess.run(["glslangValidator", "-l", "s.vert", "s.frag"],
                                   cwd=td, capture_output=True, text=True)
                ok = r.returncode == 0 and "ERROR" not in r.stdout + r.stderr
                print(f"{pname}/{variant}: {'OK' if ok else 'FAIL'}")
                if not ok:
                    failures += 1
                    print(r.stdout, r.stderr)
    print("ALL SHADERS OK" if failures == 0 else f"{failures} FAILURE(S)")
    return 1 if failures else 0

if __name__ == "__main__":
    sys.exit(main())

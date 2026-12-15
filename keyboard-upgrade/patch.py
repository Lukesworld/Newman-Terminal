#!/usr/bin/env python3
import pathlib,re,sys
root=pathlib.Path(sys.argv[1])
files=list(root.glob("smali*/com/ben/devkeyboard/ui/DevKeyboardService.smali"))
assert len(files)==1,files
p=files[0];s=p.read_text()
helper="Lcom/ben/devkeyboard/ui/KeyboardUpgrade;"
def hook(name,ret,method):
 global s
 pat=r"(?ms)^\.method [^\n]*\b"+re.escape(name)+r"\n.*?^\.end method"
 m=re.search(pat,s)
 if not m: raise RuntimeError("Missing "+name)
 body=m.group()
 body,n=re.subn(r"(?m)^(\s*)("+ret+r")\s*$",lambda a:a[1]+"invoke-static/range {p0 .. p0}, "+helper+"->"+method+"(Landroid/inputmethodservice/InputMethodService;)V\n"+a[1]+a[2],body)
 if not n: raise RuntimeError("Missing return "+name)
 s=s[:m.start()]+body+s[m.end():]
hook("onCreateInputView()Landroid/view/View;",r"return-object [vp]\d+","attach")
hook("onStartInputView(Landroid/view/inputmethod/EditorInfo;Z)V",r"return-void","start")
if re.search(r"(?m)^\.method .*\bonFinishInputView\(Z\)V",s):
 hook("onFinishInputView(Z)V",r"return-void","finish")
else:
 s+="\n.method public onFinishInputView(Z)V\n    .locals 0\n    invoke-static/range {p0 .. p0}, "+helper+"->finish(Landroid/inputmethodservice/InputMethodService;)V\n    invoke-super {p0, p1}, Landroid/inputmethodservice/InputMethodService;->onFinishInputView(Z)V\n    return-void\n.end method\n"
p.write_text(s)
print("Patched original keyboard lifecycle:",p)

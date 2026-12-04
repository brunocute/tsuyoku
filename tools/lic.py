import os, re, sys, glob
C=os.path.expanduser('~/.gradle/caches/modules-2/files-2.1')
def pom(g,a,v):
    fs=glob.glob(os.path.join(C,g,a,v,'*','*.pom'))
    return open(fs[0],encoding='utf-8',errors='ignore').read() if fs else None
def lic(g,a,v,depth=0):
    p=pom(g,a,v)
    if p is None: return None, 'no pom'
    ls=re.findall(r'<license>.*?</license>',p,re.S)
    if ls:
        out=[]
        for l in ls:
            n=re.search(r'<name>\s*(.*?)\s*</name>',l,re.S); u=re.search(r'<url>\s*(.*?)\s*</url>',l,re.S)
            out.append(((n.group(1) if n else '?').strip(), (u.group(1) if u else '').strip()))
        return out, 'pom'
    m=re.search(r'<parent>(.*?)</parent>',p,re.S)
    if m and depth<4:
        pg=re.search(r'<groupId>(.*?)</groupId>',m.group(1)).group(1); pa=re.search(r'<artifactId>(.*?)</artifactId>',m.group(1)).group(1); pv=re.search(r'<version>(.*?)</version>',m.group(1)).group(1)
        r,src=lic(pg,pa,pv,depth+1)
        return r, 'parent '+pg+':'+pa if r else src
    return None, 'pom has no licence'
for line in open(sys.argv[1]):
    g,a,v=line.strip().split(':')
    r,src=lic(g,a,v)
    print(f"{g}:{a}:{v}\t{src}\t{r}")

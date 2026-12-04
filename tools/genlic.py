import ast, collections, sys
groups=collections.OrderedDict()
canon={
 'apache':('Apache License 2.0','https://www.apache.org/licenses/LICENSE-2.0'),
}
def key(lics):
    names=[n for n,u in lics]
    if all('apache' in n.lower() for n in names): return canon['apache']
    if any('libyuv' in u for n,u in lics): return ('Apache License 2.0, and BSD (libyuv, bundled)','https://www.apache.org/licenses/LICENSE-2.0 and https://chromium.googlesource.com/libyuv/libyuv/+/refs/heads/main/LICENSE')
    n,u=lics[0]
    if n.startswith('BSD-3'): return ('BSD 3-Clause License',u)
    if n=='BSD': return ('BSD 2-Clause License',u)
    if 'MIT' in n: return ('MIT License','https://opensource.org/licenses/MIT')
    return (n,u)
for line in open(sys.argv[1],encoding='utf-8'):
    art,src,l=line.rstrip('\n').split('\t')
    if art.endswith('-bom:'+art.split(':')[-1]) or ':firebase-bom:' in art or '-bom:' in art: continue
    if 'listenablefuture:9999' in art: continue
    k=key(ast.literal_eval(l))
    groups.setdefault(k,[]).append(art)
order=sorted(groups, key=lambda k:(-len(groups[k]),k[0]))
out=[]
out.append('# Third-party licences\n')
out.append('Tsuyoku is built with the open source and Google libraries, data and assets below. Each library\'s licence was read from its own published Maven POM (the file its maintainers ship with it), for the exact version this app uses. Map, model and font terms were read from their own websites. The same text is in the app under Settings > Licences.\n')
out.append('## Not code\n')
out.append('- **Gemma** (the optional on-phone AI coach model, downloaded from Google Play as an asset pack, never bundled in the base app). Gemma is provided under and subject to the Gemma Terms of Use found at gemma.ai/resources/terms. Use of Gemma is also subject to the Gemma Prohibited Use Policy at gemma.ai/resources/prohibited-use. Source: https://gemma.ai/resources/terms (formerly ai.google.dev/gemma/terms).')
out.append('- **Map data**: © OpenStreetMap contributors, available under the Open Database License (ODbL), https://www.openstreetmap.org/copyright. Tiles and styles from OpenFreeMap (https://openfreemap.org, no key, MIT-licensed project) using the OpenMapTiles schema (© OpenMapTiles). Credited on the live map (MapLibre\'s attribution button) and on the finish animation.')
out.append('- **Space Grotesk** font: Copyright 2020 The Space Grotesk Project Authors (https://github.com/floriankarsten/space-grotesk), SIL Open Font License 1.1. Full text at the end of Settings > Licences (app/src/main/assets/licenses/SpaceGrotesk-OFL.txt).')
out.append('- **Weather**: data from WeatherAPI.com, credited on Home ("Weather by WeatherAPI.com").')
out.append('- **Pose models**: part of ML Kit Pose Detection (ML Kit Terms of Service, below).\n')
out.append('## Libraries\n')
for k in order:
    name,url=k
    out.append(f'### {name}\n')
    out.append(f'{url}\n')
    for a in sorted(groups[k]): out.append(f'- {a}')
    out.append('')
open(sys.argv[2],'w',encoding='utf-8',newline='\n').write('\n'.join(out))

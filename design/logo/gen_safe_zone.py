from PIL import Image, ImageDraw
S=8; BASE=512
BLUE=(37,99,235); WHITE=(255,255,255); LIGHT=(191,219,254)
LP=[(248.2,236.5),(113.0,197.5),(113.0,345.7),(248.2,382.1)]
RP=[(263.8,236.5),(399.0,197.5),(399.0,345.7),(263.8,382.1)]
DOT=(256.0,161.1,31.2)
FRAC=0.80
def layer(px):
    n=px*S; sc=px/BASE*FRAC; ox=(512-512*FRAC)/2
    im=Image.new('RGBA',(n,n),(0,0,0,0)); d=ImageDraw.Draw(im)
    for poly,c in ((LP,WHITE),(RP,LIGHT)):
        d.polygon([((ox+x)*sc*S,(ox+y)*sc*S) for x,y in poly], fill=c)
    cx,cy,r=DOT
    d.ellipse([((ox+cx-r)*sc)*S,((ox+cy-r)*sc)*S,((ox+cx+r)*sc)*S,((ox+cy+r)*sc)*S], fill=WHITE)
    return im
def masked(px, kind):
    n=px*S
    bg=Image.new('RGBA',(n,n),(0,0,0,0)); d=ImageDraw.Draw(bg)
    d.rectangle([0,0,n-1,n-1], fill=BLUE+(255,))
    m=Image.new('L',(n,n),0); dm=ImageDraw.Draw(m)
    if kind=='circle': dm.ellipse([0,0,n-1,n-1], fill=255)
    elif kind=='squircle': dm.rounded_rectangle([0,0,n-1,n-1], radius=int(n*0.22), fill=255)
    else: dm.rectangle([0,0,n-1,n-1], fill=255)
    bg.putalpha(m)
    out=Image.alpha_composite(bg, layer(px))
    out.putalpha(m)
    return out.resize((px,px), Image.LANCZOS)
def guides(px):
    n=px*S
    bg=Image.new('RGBA',(n,n),(0,0,0,0)); d=ImageDraw.Draw(bg)
    d.rectangle([0,0,n-1,n-1], fill=BLUE+(255,))
    out=Image.alpha_composite(bg, layer(px)).resize((px,px), Image.LANCZOS)
    dd=ImageDraw.Draw(out)
    def R(u): return u/108*px
    dd.ellipse([R(21),R(21),R(87),R(87)], outline=(255,0,0,255), width=2)
    dd.rectangle([R(18),R(18),R(90),R(90)], outline=(255,255,0,255), width=2)
    return out
px=240
sheet=Image.new('RGBA',(4*px+5*20, px+2*20),(255,255,255,255))
for i,k in enumerate(['circle','squircle','square','guides']):
    img = guides(px) if k=='guides' else masked(px,k)
    sheet.paste(img,(20+i*(px+20),20),img)
sheet.save('adaptive-safe-zone.png')
masked(512,'squircle').save('preview-launcher.png')
print('ok')

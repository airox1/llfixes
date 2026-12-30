import sys
from PIL import Image, ImageDraw

O=(40,24,12); B=(240,206,120); b=(196,150,64); d=(130,90,34); P=(58,38,24); p=(44,28,18)
E=(236,224,196); K=(34,22,14); I=(250,246,236); R=(178,52,40); e=(120,104,84)
def sprite(state, hover=False):
    W,H=13,11
    s=Image.new('RGBA',(W,H),(0,0,0,0))
    rim_l = (255,228,150) if hover else B
    plate = (72,48,30) if hover else P
    for y in range(H):
        for x in range(W):
            if (x in (0,W-1) and y in (0,H-1)): continue
            if x==0 or y==0 or x==W-1 or y==H-1: c=O
            elif x==1 or y==1: c=rim_l
            elif x==W-2 or y==H-2: c=d
            else: c=plate
            s.putpixel((x,y),c+(255,))
    eye=["..EEEEE..",
         ".EEKKKEE.",
         "EEKIKKKEE",
         ".EEKKKEE.",
         "..EEEEE.."]
    # inner plate x2..10, y2..8 (9x7): eye on rows 3..7
    for j,row in enumerate(eye):
        for i,ch in enumerate(row):
            if ch=='.': continue
            col={'E':E,'K':K,'I':I}[ch]
            if state=='hidden': col={'E':e,'K':(60,44,30),'I':e}[ch]
            s.putpixel((2+i,3+j),col+(255,))
    if state=='hidden':   # a red slash corner to corner across the eye
        for k in range(7):
            x,y=9-k,2+k
            s.putpixel((x,y),R+(255,))
            if x+1<=10: s.putpixel((x+1,y),(110,30,22,255))
    return s
if __name__=='__main__':
    for st in ('shown','hidden'):
        for hv in (False,True):
            sp=sprite(st,hv); big=Image.new('RGB',(13*8+32,11*8+32),(255,0,255)); big.paste(sp.resize((13*8,11*8),Image.NEAREST),(16,16),sp.resize((13*8,11*8),Image.NEAREST))
            big.save(f'eye_{st}{"_hover" if hv else ""}.png')
    row=Image.new('RGB',(4*136,120),(255,0,255))
    for i,n in enumerate(('shown','shown_hover','hidden','hidden_hover')): row.paste(Image.open(f'eye_{n}.png'),(i*136,0))
    row.save('eye_sheet.png')

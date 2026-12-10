from PIL import Image, ImageDraw, ImageFilter

W, H = 1080, 1920
PX, PY, PW, PH = 190, 352, 700, 1517

bg = Image.open('promo/assets/bg.png').convert('RGBA')
topbar = Image.open('promo/assets/topbar.png').convert('RGBA')
frame = Image.open('promo/assets/phone_frame.png').convert('RGBA')
mask = Image.open('promo/assets/phone_mask.png').convert('L')
cap = Image.open('promo/assets/cap_listen.png').convert('RGBA')

screen = Image.open('promo/raw/b_5.6.jpg').convert('RGB').resize((PW, PH), Image.LANCZOS)
rounded = screen.convert('RGBA')
rounded.putalpha(mask)

scene = bg.copy()
scene.alpha_composite(rounded, (PX, PY))
scene.alpha_composite(frame)
scene.alpha_composite(topbar, (0, 20))
scene.alpha_composite(cap, ((W - cap.width) // 2, 196))
scene.convert('RGB').resize((540, 960)).save('promo/preview_scene.jpg', quality=90)
print('ok')

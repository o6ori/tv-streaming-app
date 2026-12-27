import numpy as np,subprocess,wave
fps,N,W,H,SR=30,300,640,360,48000   # 10 s, flash + beep at the middle of every second-2 cycle
per=2.0
a=np.zeros(int(SR*N/fps),np.float32)
for k in range(5):
    s=int((k*per+1.0)*SR);n=int(.06*SR);t=np.arange(n)/SR
    a[s:s+n]=.5*np.sin(2*np.pi*1000*t)*np.minimum(1,np.minimum(t/.002,(t[-1]-t)/.01)).clip(0,1)
w=wave.open('a.wav','wb');w.setnchannels(2);w.setsampwidth(2);w.setframerate(SR)
w.writeframes(np.repeat((a*32767).astype(np.int16),2).tobytes());w.close()
p=subprocess.Popen(['ffmpeg','-y','-loglevel','error','-f','rawvideo','-pix_fmt','rgb24','-s',f'{W}x{H}','-r',str(fps),'-i','-','-i','a.wav','-c:v','libx264','-profile:v','main','-pix_fmt','yuv420p','-crf','20','-g','15','-bf','0','-c:a','flac','-shortest','sync_test.mkv'],stdin=subprocess.PIPE)
for i in range(N):
    t=(i/fps)%per; f=np.full((H,W,3),13,np.uint8)
    f[176:184,40:600]=(43,45,52); f[140:220,317:323]=(200,200,205)
    x=int(40+560*t/per); f[150:210,max(0,x-5):x+5]=(255,255,255)
    if 1.0-1e-6<=t<1.0+3/fps-1e-6: f[:]=255; f[140:220,317:323]=13
    p.stdin.write(f.tobytes())
p.stdin.close();p.wait()

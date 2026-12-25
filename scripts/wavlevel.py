import wave,array,sys
w=wave.open(sys.argv[1]); r=w.getframerate(); n=w.getnframes(); a=array.array('h',w.readframes(n)); ch=w.getnchannels()
print(r,ch,round(n/r,1),'s (second:peak/rms)')
print('  '.join(f"{i//(r*ch)}:{max(map(abs,b))}/{int((sum(x*x for x in b[::7])/max(1,len(b[::7])))**.5)}" for i in range(0,n*ch,r*ch) for b in [a[i:i+r*ch]]))

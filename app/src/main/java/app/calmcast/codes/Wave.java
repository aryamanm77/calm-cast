package app.calmcast.codes;

import com.google.zxing.common.reedsolomon.GenericGF;
import com.google.zxing.common.reedsolomon.ReedSolomonDecoder;
import com.google.zxing.common.reedsolomon.ReedSolomonEncoder;
import com.google.zxing.common.reedsolomon.ReedSolomonException;
import java.util.Arrays;
import java.util.zip.CRC32;

/** CalmCast waveform v1. Shared by the Android renderer and the luminance reader. */
public final class Wave {
    private Wave() {}
    static final int[] SIZES = {16,30,46,58};
    private static final int[] PARITY = {4,8,10,14};
    public static final int MAX = 38;
    public static final double OUTER = 4.45, INNER = 2.25, RADIUS = .71;
    public static int span(int bars) { return 12 + 2*bars; }
    public static double x(int i) { return 7 + 2*i; }
    public static double level(int value) { return 2.4 + 2.9 * value; }

    private static int size(int n) {
        for (int i=0; i<SIZES.length; i++) if (n<=SIZES[i]-PARITY[i]) return i;
        throw new IllegalArgumentException("Content exceeds waveform capacity");
    }
    public static byte[] packet(int type, byte[] data) {
        if (type<1 || type>8 || data.length<1 || data.length>MAX)
            throw new IllegalArgumentException("Invalid type or length");
        byte[] p = new byte[data.length+6];
        p[0]=(byte)(16+type); p[1]=(byte)data.length;
        System.arraycopy(data,0,p,2,data.length);
        CRC32 crc=new CRC32();
        crc.update(p,0,p.length-4);
        for(int i=0;i<4;i++) p[p.length-1-i]=(byte)(crc.getValue() >>> (i*8));
        return p;
    }
    public static boolean valid(byte[] p) {
        return p!=null && p.length>=7 && p.length<=MAX+6 && p[0]>=17 && p[0]<=24
            && p[1]==p.length-6 && Arrays.equals(p,packet(p[0]-16,Arrays.copyOfRange(p,2,p.length-4)));
    }
    // Fixed whitening sequence keeps sparse identifiers and padding visually varied.
    private static int mask(int i) { return ((i+7)*173 ^ (i+3)*i*47 ^ 0x5b) & 255; }
    public static int[] bars(byte[] p) {
        if(!valid(p)) throw new IllegalArgumentException("Malformed packet");
        int k=size(p.length);
        int[] words=new int[SIZES[k]];
        for(int i=0;i<p.length;i++) words[i]=p[i]&255;
        new ReedSolomonEncoder(GenericGF.QR_CODE_FIELD_256).encode(words,PARITY[k]);
        int[] b=new int[2*words.length+2];
        b[0]=12; b[b.length-1]=2;
        for(int i=0;i<words.length;i++){
            int v=words[i]^mask(i);
            b[2*i+1]=v>>4; b[2*i+2]=v&15;
        }
        return b;
    }
    public static byte[] decode(int[] b) {
        if(b==null || b.length<4 || b[0]!=12 || b[b.length-1]!=2) return null;
        int k=0;
        while(k<SIZES.length && b.length!=2*SIZES[k]+2) k++;
        if(k==SIZES.length) return null;
        for(int v:b) if(v<0 || v>15) return null;
        int[] words=new int[SIZES[k]];
        for(int i=0;i<words.length;i++) words[i]=((b[2*i+1]<<4)|b[2*i+2])^mask(i);
        try {
            new ReedSolomonDecoder(GenericGF.QR_CODE_FIELD_256).decode(words,PARITY[k]);
        } catch (ReedSolomonException | IllegalArgumentException | ArithmeticException e) { return null; }
        int n=words[1]+6;
        if(n>words.length-PARITY[k] || k!=size(n)) return null;
        for(int i=n;i<words.length-PARITY[k];i++) if(words[i]!=0) return null;
        byte[] p=new byte[n];
        for(int i=0;i<n;i++) p[i]=(byte)words[i];
        return valid(p)?p:null;
    }
}

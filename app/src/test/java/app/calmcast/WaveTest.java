package app.calmcast;

import app.calmcast.codes.*;
import static org.junit.Assert.*;
import org.junit.Test;
import java.util.*;

public class WaveTest {
    @Test public void canonicalPacketsAndDamage(){
        Random rng=new Random(33);
        for(int type=1;type<=8;type++) for(int length=1; length<=Wave.MAX; length++){
            byte[] body=new byte[length]; rng.nextBytes(body);
            byte[] p=Wave.packet(type,body);
            int[] bars=Wave.bars(p);
            assertArrayEquals(bars,Wave.bars(Wave.packet(type,body)));
            assertArrayEquals(p,Wave.decode(bars));
            bars[3]^=11; bars[7]^=4;
            assertArrayEquals(p,Wave.decode(bars));
            Arrays.fill(bars,1,bars.length-1,3);
            assertNull(Wave.decode(bars));
            p[2]^=3; assertFalse(Wave.valid(p));
            p[0]=33; assertFalse(Wave.valid(p));
        }
    }
}

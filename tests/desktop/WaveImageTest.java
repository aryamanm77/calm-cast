package app.calmcast;

import app.calmcast.codes.*;
import static org.junit.Assert.*;
import org.junit.Test;
import java.awt.*;
import java.awt.geom.*;
import java.awt.image.BufferedImage;
import java.io.*;
import java.util.*;
import javax.imageio.*;
import javax.imageio.stream.MemoryCacheImageOutputStream;

public class WaveImageTest {
    private static BufferedImage draw(byte[] p){
        int[] bars=Wave.bars(p);
        int span=Wave.span(bars.length);
        BufferedImage image=new BufferedImage((span+12)*10,360,BufferedImage.TYPE_INT_RGB);
        Graphics2D g=image.createGraphics();
        g.setRenderingHint(RenderingHints.KEY_ANTIALIASING,RenderingHints.VALUE_ANTIALIAS_ON);
        g.scale(10,10);g.translate(6,6);
        g.setColor(Color.WHITE);g.fillRect(-6,-6,span+12,36);
        for(int x:new int[]{0,span})for(int y:new int[]{0,24}){
            for(double r:new double[]{Wave.OUTER,Wave.INNER}){
                g.setColor(r==Wave.OUTER?Color.BLACK:Color.WHITE);
                g.fill(new Ellipse2D.Double(x-r,y-r,r*2,r*2));
            }
        }
        g.setColor(Color.BLACK);
        for(int i=0;i<bars.length;i++){
            double top=Wave.level(bars[i]>>2),bot=Wave.level(bars[i]&3);
            g.fill(new RoundRectangle2D.Double(Wave.x(i)-Wave.RADIUS,12-top,2*Wave.RADIUS,top+bot,1.42,1.42));
        }
        g.dispose();
        return image;
    }
    private static BufferedImage compress(BufferedImage image) throws IOException {
        ByteArrayOutputStream bytes=new ByteArrayOutputStream();
        ImageWriter writer=ImageIO.getImageWritersByFormatName("jpeg").next();
        ImageWriteParam options=writer.getDefaultWriteParam();
        options.setCompressionMode(ImageWriteParam.MODE_EXPLICIT);
        options.setCompressionQuality(.46f);
        try(MemoryCacheImageOutputStream out=new MemoryCacheImageOutputStream(bytes)){
            writer.setOutput(out);
            writer.write(null,new IIOImage(image,null,null),options);
        } finally { writer.dispose(); }
        return ImageIO.read(new ByteArrayInputStream(bytes.toByteArray()));
    }
    @Test public void transformedImages() throws Exception {
        WaveReader reader=new WaveReader();
        Random rng=new Random(87);
        int total=0;
        for(int len:new int[]{2,10,24,36}) {
            byte[] body=new byte[len];rng.nextBytes(body);
            byte[] p=Wave.packet(2,body);
            BufferedImage source=draw(p);
            for(double angle:new double[]{0,90,180,270,19,-34}) for(boolean dim:new boolean[]{false,true}){
                int size=dim?960:740;
                double rad=Math.toRadians(angle),scale=source.getWidth()/(.83*size);
                BufferedImage test=new BufferedImage(size,size,BufferedImage.TYPE_INT_RGB);
                for(int y=0;y<size;y++)for(int x=0;x<size;x++){
                    double a=(x-size*.5)*scale,b=(y-size*.5)*scale;
                    double u=a*Math.cos(rad)+b*Math.sin(rad),v=b*Math.cos(rad)-a*Math.sin(rad);
                    double z=1+(dim?.23*u/source.getWidth():0);
                    int sx=(int)(u/z+source.getWidth()*.5),sy=(int)(v/z+180);
                    int value=29;
                    if(sx>=0 && sx<source.getWidth() && sy>=0 && sy<360)
                        value=((source.getRGB(sx,sy)&255)==255)?(dim?98+x*43/size:226):19;
                    int gray=value+rng.nextInt(13)-6;
                    test.setRGB(x,y,gray*65793);
                }
                BufferedImage compressed=compress(test);
                byte[] data=new byte[size*size];
                for(int i=0;i<data.length;i++)data[i]=(byte)compressed.getRGB(i%size,i/size);
                assertArrayEquals("length "+len+" rotation "+angle+" dim "+dim,p,reader.read(data,size,size));
                total++;
            }
        }
        assertEquals(48,total);
        byte[] noise=new byte[800*600];rng.nextBytes(noise);
        assertNull(reader.read(noise,800,600));
    }
}

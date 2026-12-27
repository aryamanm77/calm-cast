package app.calmcast.codes;

import java.util.ArrayList;
import java.util.Arrays;
import java.util.List;
import static java.lang.Math.*;

/** Single-threaded reusable reader. The input is row-major, unsigned 8-bit luminance. */
public final class WaveReader {
    private int w,h;
    private byte[] pixels, binary = new byte[0];
    private int[] queue = new int[0], sums = new int[0];
    private static final class Dot {
        final double x,y,r;
        Dot(double x,double y,double r){this.x=x;this.y=y;this.r=r;}
        double distance(Dot b){return hypot(x-b.x,y-b.y);}
    }
    public byte[] read(byte[] data,int width,int height) {
        if(width<40||height<40||width>2400||height>2400||width*height>3300000||data.length<width*height) return null;
        w=width;h=height;pixels=data;
        int n=w*h;
        if(binary.length<n){binary=new byte[n];queue=new int[n];}
        int[] hist=new int[256]; long sum=0;
        for(int i=0;i<n;i++){int v=data[i]&255;hist[v]++;sum+=v;}
        long left=0; int count=0, threshold=0;
        double best=0;
        for(int i=0;i<255;i++){
            count+=hist[i];left+=(long)i*hist[i];
            if(count==0||count==n) continue;
            double diff=left/(double)count-(sum-left)/(double)(n-count);
            double score=diff*diff*count*(n-count);
            if(score>best){threshold=i;best=score;}
        }
        if(best==0) return null;
        for(int i=0;i<n;i++) binary[i]=(byte)((data[i]&255)>threshold?1:0);
        byte[] p=locate();
        if(p!=null) return p;
        // Local mean threshold handles a bright image on a dark screen and uneven lighting.
        int stride=w+1, k=max(10,max(w,h)/32);
        if(sums.length<stride*(h+1)) sums=new int[stride*(h+1)];
        Arrays.fill(sums,0,stride,0);
        for(int y=0;y<h;y++){
            int s=0, base=y*stride;
            sums[base+stride]=0;
            for(int x=1;x<=w;x++){
                s+=data[y*w+x-1]&255;
                sums[base+stride+x]=sums[base+x]+s;
            }
        }
        for(int y=0;y<h;y++){
            int top=max(0,y-k),bottom=min(h,y+k+1);
            for(int x=0;x<w;x++){
                int a=max(0,x-k), b=min(w,x+k+1);
                int total=sums[bottom*stride+b]-sums[top*stride+b]-sums[bottom*stride+a]+sums[top*stride+a];
                binary[y*w+x]=(byte)(((data[y*w+x]&255)+6)*(bottom-top)*(b-a)>total?1:0);
            }
        }
        return locate();
    }
    private int visit(int pos, int tail) {
        if(binary[pos]==1){binary[pos]=0;queue[tail++]=pos;}
        return tail;
    }
    private byte[] locate(){
        List<Dot> dots=new ArrayList<>();
        for(int pos=0;pos<w*h;pos++){
            if(binary[pos]!=1) continue;
            int tail=visit(pos,0),l=w,r=0,t=h,b=0;
            long sx=0,sy=0;
            for(int j=0;j<tail;j++){
                int at=queue[j],y=at/w,x=at-y*w;
                sx+=x;sy+=y;l=min(l,x);r=max(r,x);t=min(t,y);b=max(b,y);
                if(x>0) tail=visit(at-1,tail);
                if(x<w-1) tail=visit(at+1,tail);
                if(y>0) tail=visit(at-w,tail);
                if(y<h-1) tail=visit(at+w,tail);
            }
            int dx=r-l+1,dy=b-t+1;
            if(tail<12 || dx>max(w,h)/10 || dy>max(w,h)/10 || l==0||r==w-1||t==0||b==h-1
                ||dx>dy*1.85||dy>dx*1.85||tail<dx*dy*.55||tail>dx*dy*.97) continue;
            double x=sx/(double)tail,y=sy/(double)tail,rad=sqrt(tail/PI);
            int light=sample(x,y),hits=0;
            for(int i=0;i<12;i++){
                double angle=i*PI/6;
                if(light-sample(x+rad*1.47*cos(angle),y+rad*1.47*sin(angle))>16) hits++;
            }
            if(hits>=9) dots.add(new Dot(x,y,rad));
        }
        dots.sort((a,b)->Double.compare(b.r,a.r));
        if(dots.size()>48) dots=dots.subList(0,48);
        int tries=0;
        // Try oriented pairs of short edges. The asymmetric pilot bars select the reading direction.
        for(Dot a:dots) for(Dot d:dots){
            double left=a.distance(d);
            if(left<7*a.r||left>15*a.r||left<7*d.r||left>15*d.r)continue;
            for(Dot b:dots){
                double top=a.distance(b);
                if(top<max(96,2.1*left)||top>16*left||abs((d.x-a.x)*(b.x-a.x)+(d.y-a.y)*(b.y-a.y))>.46*left*top)continue;
                for(Dot c:dots){
                    double right=b.distance(c),bottom=d.distance(c);
                    if(right<7*b.r||right>15*b.r||right<7*c.r||right>15*c.r||right<left*.54||right>left*1.84
                       ||abs(top-bottom)>.36*top || (c.x-b.x)*(d.x-a.x)+(c.y-b.y)*(d.y-a.y)<.80*left*right)continue;
                    double ratio=(top+bottom)/(left+right);
                    for(int size:Wave.SIZES){
                        int bars=size*2+2, span=Wave.span(bars);
                        if(abs(ratio*24/span-1)>.32) continue;
                        if(++tries>192) return null;
                        byte[] packet=readBars(a,b,c,d,bars,span);
                        if(packet!=null) return packet;
                    }
                }
            }
        }
        return null;
    }
    private int sample(double px,double py) {
        int x=(int)(px+.5),y=(int)(py+.5);
        return x<0||x>=w||y<0||y>=h?255:pixels[y*w+x]&255;
    }
    private double ax,bx,cx,ay,by,cy,g,hp;
    private int project(double x,double y){
        double f=1/(g*x+hp*y+1);
        return sample((ax*x+bx*y+cx)*f,(ay*x+by*y+cy)*f);
    }
    private int value(double x,double y){
        return (project(x,y)*2+project(x-.21,y)+project(x+.21,y)+project(x,y-.38)+project(x,y+.38))/6;
    }
    private int height(double x,int dir,int threshold){
        for(int i=0;i<3;i++) if(value(x,12+dir*(Wave.level(i)+1.25))>threshold)return i;
        return 3;
    }
    private byte[] readBars(Dot a,Dot b,Dot c,Dot d,int n,double span){
        // Closed form homography from the four marker centers to the image.
        double u=b.x-c.x,v=d.x-c.x,q=b.y-c.y,r=d.y-c.y;
        double dx=a.x-b.x+c.x-d.x,dy=a.y-b.y+c.y-d.y,det=u*r-v*q;
        if(abs(det)<1)return null;
        g=(dx*r-v*dy)/det; hp=(u*dy-dx*q)/det;
        if(min(1+g, min(1+hp,1+g+hp))<.4)return null;
        ax=(b.x-a.x+g*b.x)/span;ay=(b.y-a.y+g*b.y)/span;
        bx=(d.x-a.x+hp*d.x)/24;by=(d.y-a.y+hp*d.y)/24;
        cx=a.x;cy=a.y;g/=span;hp/=24;
        int[] bars=new int[n];
        for(int i=0;i<n;i++){
            double x=Wave.x(i);
            int dark=value(x,12),light=(value(x,-1)+value(x,25))/2;
            if(i==0 && light-dark<15) return null;
            int threshold=(dark+light)/2;
            bars[i]=(height(x,-1,threshold)<<2)|height(x,1,threshold);
            if(i==0 && bars[0]!=12)return null;
        }
        return Wave.decode(bars);
    }
}

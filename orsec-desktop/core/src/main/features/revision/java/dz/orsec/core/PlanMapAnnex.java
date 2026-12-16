package dz.orsec.core;

import dz.orsec.core.Domain.Record;
import java.awt.*;
import java.awt.geom.Path2D;
import java.awt.image.BufferedImage;
import java.io.*;
import java.util.List;
import javax.imageio.ImageIO;

final class PlanMapAnnex {
    private static TerritoryData.Feature route(List<TerritoryData.Feature> roads,String key,String changes){
        var f=roads.stream().filter(r->r.key.equals(key)).findFirst().orElse(null);return f==null||changes.isBlank()?f:new TerritoryData.Feature(f,changes);
    }
    static byte[] image(Record pv)throws IOException{
        if(pv==null||pv.f("routeB").isBlank())return null;
        var roads=TerritoryData.load(TerritoryData.TICHY.get(1)).join();
        var b=route(roads,pv.f("routeB"),pv.f("patchB"));if(b==null)return null;
        var a=route(roads,pv.f("routeA"),pv.f("patchA"));
        double west=b.left,east=b.right,north=b.top,south=b.bottom;if(a!=null){west=Math.min(west,a.left);east=Math.max(east,a.right);north=Math.max(north,a.top);south=Math.min(south,a.bottom);}
        int w=900,h=435;double wx=TichyData.worldX(west),ex=TichyData.worldX(east),ny=TichyData.worldY(north),sy=TichyData.worldY(south);
        double scale=Math.min((w-115)/Math.max(.000001,ex-wx),(h-115)/Math.max(.000001,sy-ny));scale=Math.min(scale,256*(1<<16));
        double ox=(wx+ex)/2-w*.5/scale,oy=(ny+sy)/2-h*.5/scale;
        var im=new BufferedImage(w,h+65,BufferedImage.TYPE_INT_RGB);Graphics2D g=im.createGraphics();
        g.setColor(new Color(239,245,240));g.fillRect(0,0,w,h+65);g.setClip(0,0,w,h);
        int z=Math.max(12,Math.min(16,(int)Math.round(Math.log(scale/256)/Math.log(2)))),n=1<<z;
        for(int x=(int)(ox*n);x<=(int)((ox+w/scale)*n);x++)for(int y=(int)(oy*n);y<=(int)((oy+h/scale)*n);y++){
            byte[] tile=TichyTiles.offlineTile(z,x,y);if(tile==null)continue;
            var raster=ImageIO.read(new ByteArrayInputStream(tile));if(raster==null)continue;
            int left=(int)Math.floor((x/(double)n-ox)*scale),top=(int)Math.floor((y/(double)n-oy)*scale);
            int end=(int)Math.ceil(((x+1d)/n-ox)*scale),bottom=(int)Math.ceil(((y+1d)/n-oy)*scale);
            g.drawImage(raster,left,top,end-left,bottom-top,null);
        }
        g.setRenderingHint(RenderingHints.KEY_ANTIALIASING,RenderingHints.VALUE_ANTIALIAS_ON);
        for(var f:new TerritoryData.Feature[]{a,b}){if(f==null)continue;var path=new Path2D.Double();for(double[] pts:f.paths)for(int i=0;i<pts.length;i+=2){
            double x=(TichyData.worldX(pts[i])-ox)*scale,y=(TichyData.worldY(pts[i+1])-oy)*scale;if(i==0)path.moveTo(x,y);else path.lineTo(x,y);}
            g.setStroke(new BasicStroke(9,BasicStroke.CAP_ROUND,BasicStroke.JOIN_ROUND));g.setColor(Color.WHITE);g.draw(path);
            g.setColor(f==a?new Color(167,68,28):new Color(0,99,110));g.setStroke(f==a?new BasicStroke(5,1,1,10,new float[]{9,6},0):new BasicStroke(5,1,1));g.draw(path);}
        g.setClip(null);g.setFont(new Font("SansSerif",Font.BOLD,17));g.setColor(new Color(167,68,28));g.drawString("A · "+(a==null?"non renseigné":a.key),15,h+23);g.setColor(new Color(0,99,110));g.drawString("B · "+b.key, w/2,h+23);
        g.setFont(new Font("SansSerif",Font.PLAIN,15));g.setColor(Color.DARK_GRAY);g.drawString("Tronçons examinés en réunion · données de l’équipe et © contributeurs OpenStreetMap",15,h+48);
        g.dispose();var bytes=new ByteArrayOutputStream();ImageIO.write(im,"png",bytes);return bytes.toByteArray();
    }
    static final String EMBED="""
        <w:p><w:r><w:drawing><wp:inline xmlns:wp="http://schemas.openxmlformats.org/drawingml/2006/wordprocessingDrawing">
        <wp:extent cx="5800000" cy="3222222"/><wp:docPr id="1" name="Tronçons examinés"/>
        <a:graphic xmlns:a="http://schemas.openxmlformats.org/drawingml/2006/main"><a:graphicData uri="http://schemas.openxmlformats.org/drawingml/2006/picture">
        <pic:pic xmlns:pic="http://schemas.openxmlformats.org/drawingml/2006/picture"><pic:nvPicPr><pic:cNvPr id="1" name="Carte des tronçons"/><pic:cNvPicPr/></pic:nvPicPr>
        <pic:blipFill><a:blip xmlns:r="http://schemas.openxmlformats.org/officeDocument/2006/relationships" r:embed="rMap"/><a:stretch><a:fillRect/></a:stretch></pic:blipFill>
        <pic:spPr><a:xfrm><a:off x="0" y="0"/><a:ext cx="5800000" cy="3222222"/></a:xfrm><a:prstGeom prst="rect"><a:avLst/></a:prstGeom></pic:spPr>
        </pic:pic></a:graphicData></a:graphic></wp:inline></w:drawing></w:r></w:p>
        """;
}

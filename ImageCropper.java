import java.io.BufferedReader;
import java.io.File;
import java.io.InputStream;
import java.io.InputStreamReader;
import java.net.URI;
import java.net.URL;
import java.net.URLConnection;
import java.util.regex.Matcher;
import java.util.regex.Pattern;
import javax.imageio.ImageIO;
import java.awt.AlphaComposite;
import java.awt.Graphics2D;
import java.awt.RenderingHints;
import java.awt.geom.Ellipse2D;
import java.awt.image.BufferedImage;

public class ImageCropper {
    public static void main(String[] args) {
        if (args.length < 2) {
            System.err.println("Usage: ImageCropper <pageUrl> <outputPath>");
            System.exit(1);
        }
        String pageUrl = args[0];
        String outputPath = args[1];
        
        try {
            File destFilePng = new File(outputPath);
            destFilePng.getParentFile().mkdirs();
            
            URL url = new URI(pageUrl).toURL();
            URLConnection connection = url.openConnection();
            connection.setRequestProperty("User-Agent", "Mozilla/5.0 (Windows NT 10.0; Win64; x64) AppleWebKit/537.36");
            
            StringBuilder htmlBuilder = new StringBuilder();
            try (BufferedReader reader = new BufferedReader(new InputStreamReader(connection.getInputStream(), "UTF-8"))) {
                String line;
                while ((line = reader.readLine()) != null) {
                    htmlBuilder.append(line).append("\n");
                }
            }
            String html = htmlBuilder.toString();
            
            Pattern pattern = Pattern.compile("<meta property=\"og:image\" content=\"([^\"]+)\"");
            Matcher matcher = pattern.matcher(html);
            if (matcher.find()) {
                String imageUrl = matcher.group(1);
                System.out.println(">>> User-supplied Image URL found: " + imageUrl);
                
                URL imgUrl = new URI(imageUrl).toURL();
                URLConnection imgConnection = imgUrl.openConnection();
                imgConnection.setRequestProperty("User-Agent", "Mozilla/5.0");
                
                BufferedImage srcImage = ImageIO.read(imgConnection.getInputStream());
                if (srcImage != null) {
                    int w = srcImage.getWidth();
                    int h = srcImage.getHeight();
                    int size = Math.min(w, h);
                    
                    BufferedImage dstImage = new BufferedImage(size, size, BufferedImage.TYPE_INT_ARGB);
                    Graphics2D g2 = dstImage.createGraphics();
                    
                    g2.setRenderingHint(RenderingHints.KEY_ANTIALIASING, RenderingHints.VALUE_ANTIALIAS_ON);
                    g2.setRenderingHint(RenderingHints.KEY_RENDERING, RenderingHints.VALUE_RENDER_QUALITY);
                    
                    g2.setComposite(AlphaComposite.Src);
                    g2.fill(new Ellipse2D.Double(0, 0, size, size));
                    
                    g2.setComposite(AlphaComposite.SrcIn);
                    int x = (size - w) / 2;
                    int y = (size - h) / 2;
                    g2.drawImage(srcImage, x, y, null);
                    g2.dispose();
                    
                    ImageIO.write(dstImage, "PNG", destFilePng);
                    System.out.println(">>> Standalone ImageCropper succeeded! Saved circular PNG to " + destFilePng.getAbsolutePath());
                } else {
                    System.err.println(">>> Error: ImageIO could not decode image.");
                }
            } else {
                System.err.println(">>> Could not locate og:image meta tag in page source.");
            }
        } catch (Exception e) {
            System.err.println(">>> Error downloading/cropping custom user icon: " + e.getMessage());
            e.printStackTrace();
        }
    }
}

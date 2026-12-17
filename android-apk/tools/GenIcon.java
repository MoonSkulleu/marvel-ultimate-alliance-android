import javax.imageio.ImageIO;
import java.awt.Color;
import java.awt.Font;
import java.awt.FontMetrics;
import java.awt.Graphics2D;
import java.awt.RenderingHints;
import java.awt.image.BufferedImage;
import java.io.File;

/**
 * Gera os \u00EDcones do app (mipmap-*) de forma program\u00E1tica.
 *
 * Uso: java -Djava.awt.headless=true GenIcon.java <dir-res> [capa.png]
 *
 * Se a capa for fornecida, \u00E9 cortada no centro (quadrada) e vira o
 * \u00EDcone. Sem capa, usa o design de reserva: fundo escuro, c\u00EDrculo
 * vermelho e letra "M" branca.
 */
public class GenIcon {

    public static void main(String[] args) throws Exception {
        File resDir = new File(args.length > 0 ? args[0] : "res");
        BufferedImage square = null;
        if (args.length > 1) {
            File cover = new File(args[1]);
            if (cover.isFile()) {
                BufferedImage src = ImageIO.read(cover);
                if (src != null) square = centerSquare(src);
            }
        }

        int[] sizes = {48, 72, 96, 144, 192};
        String[] dens = {"mdpi", "hdpi", "xhdpi", "xxhdpi", "xxxhdpi"};

        for (int i = 0; i < sizes.length; i++) {
            int s = sizes[i];
            BufferedImage img = new BufferedImage(s, s, BufferedImage.TYPE_INT_ARGB);
            Graphics2D g = img.createGraphics();
            g.setRenderingHint(RenderingHints.KEY_ANTIALIASING, RenderingHints.VALUE_ANTIALIAS_ON);
            g.setRenderingHint(RenderingHints.KEY_INTERPOLATION, RenderingHints.VALUE_INTERPOLATION_BILINEAR);

            if (square != null) {
                // capa cortada no centro, preenchendo o \u00EDcone inteiro
                g.drawImage(square, 0, 0, s, s, null);
            } else {
                // design de reserva (sem capa)
                g.setColor(new Color(0x14, 0x16, 0x1C));
                g.fillRoundRect(0, 0, s, s, s / 5, s / 5);
                g.setColor(new Color(0xE6, 0x25, 0x35));
                int m = Math.max(1, s / 5);
                g.fillOval(m, m, s - 2 * m, s - 2 * m);
                g.setColor(Color.WHITE);
                g.setFont(new Font(Font.SANS_SERIF, Font.BOLD, (int) (s * 0.45)));
                FontMetrics fm = g.getFontMetrics();
                String t = "M";
                int x = (s - fm.stringWidth(t)) / 2;
                int y = (s - fm.getHeight()) / 2 + fm.getAscent();
                g.drawString(t, x, y);
            }
            g.dispose();

            File out = new File(resDir, "mipmap-" + dens[i]);
            if (!out.mkdirs() && !out.isDirectory()) {
                throw new RuntimeException("n\u00E3o criou " + out);
            }
            ImageIO.write(img, "png", new File(out, "ic_launcher.png"));
        }
        System.out.println(square != null
                ? "Icones gerados a partir da capa (corte central) em " + resDir
                : "Icones de reserva gerados em " + resDir);
    }

    /** Corte central quadrado: lados iguais ao menor lado, centrado. */
    static BufferedImage centerSquare(BufferedImage src) {
        int w = src.getWidth(), h = src.getHeight();
        int side = Math.min(w, h);
        int x = (w - side) / 2;
        int y = (h - side) / 2;
        return src.getSubimage(x, y, side, side);
    }
}

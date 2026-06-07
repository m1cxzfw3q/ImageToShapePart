import javax.imageio.ImageIO;
import javax.swing.*;
import javax.swing.border.EmptyBorder;
import java.awt.*;
import java.awt.datatransfer.DataFlavor;
import java.awt.datatransfer.StringSelection;
import java.awt.dnd.*;
import java.awt.event.*;
import java.awt.image.BufferedImage;
import java.io.File;
import java.io.FileWriter;
import java.io.IOException;
import java.util.ArrayList;
import java.util.List;

public class ImageToShapePart extends JFrame {
    private BufferedImage originalImage;
    private JLabel statusLabel;
    private JProgressBar progressBar;
    private JTextArea outputArea;
    private ImagePanel previewPanel;
    private JButton convertBtn, copyBtn, saveBtn;
    private String generatedHJson;
    private boolean isSymmetric;
    private int totalBlocks;
    private static final double PIXEL_SIZE = 0.25;
    private JSpinner layerSpinner;          // 支持小数的 layer 控件，默认 -1

    private static class Block {
        double x, y;
        double radius;
        String color;
    }
    private List<Block> blocks;

    // 自定义图片预览面板，支持滚轮缩放和鼠标拖拽平移
    class ImagePanel extends JPanel {
        private BufferedImage image;
        private double zoom = 1.0;
        private int panX = 0, panY = 0;
        private Point dragStart;

        public ImagePanel() {
            setBackground(Color.DARK_GRAY);
            setPreferredSize(new Dimension(400, 400));
            addMouseWheelListener(e -> {
                if (image == null) return;
                double delta = e.getPreciseWheelRotation();
                double oldZoom = zoom;
                zoom *= (1 - delta * 0.1);
                zoom = Math.max(0.1, Math.min(10.0, zoom));
                Point mouse = e.getPoint();
                int oldWidth = (int)(image.getWidth() * oldZoom);
                int oldHeight = (int)(image.getHeight() * oldZoom);
                int newWidth = (int)(image.getWidth() * zoom);
                int newHeight = (int)(image.getHeight() * zoom);
                if (oldWidth > 0 && oldHeight > 0) {
                    double ratioX = (double)mouse.x / oldWidth;
                    double ratioY = (double)mouse.y / oldHeight;
                    panX = (int)(panX + (mouse.x - ratioX * newWidth));
                    panY = (int)(panY + (mouse.y - ratioY * newHeight));
                }
                revalidate();
                repaint();
            });
            addMouseListener(new MouseAdapter() {
                public void mousePressed(MouseEvent e) {
                    if (image != null) dragStart = e.getPoint();
                }
                public void mouseReleased(MouseEvent e) {
                    dragStart = null;
                }
            });
            addMouseMotionListener(new MouseAdapter() {
                public void mouseDragged(MouseEvent e) {
                    if (dragStart != null && image != null) {
                        int dx = e.getX() - dragStart.x;
                        int dy = e.getY() - dragStart.y;
                        panX += dx;
                        panY += dy;
                        dragStart = e.getPoint();
                        repaint();
                    }
                }
            });
        }

        public void setImage(BufferedImage img) {
            this.image = img;
            zoom = 1.0;
            panX = 0;
            panY = 0;
            revalidate();
            repaint();
        }

        @Override
        protected void paintComponent(Graphics g) {
            super.paintComponent(g);
            if (image == null) return;
            Graphics2D g2d = (Graphics2D) g;
            int w = (int)(image.getWidth() * zoom);
            int h = (int)(image.getHeight() * zoom);
            g2d.drawImage(image, panX, panY, w, h, null);
        }
    }

    public ImageToShapePart() {
        setTitle("图片转 ShapePart（layer 默认 -1，值为 -1 时不输出）");
        setDefaultCloseOperation(JFrame.EXIT_ON_CLOSE);
        setSize(1000, 750);
        setLocationRelativeTo(null);
        initUI();
        setupDragDrop();
    }

    private void initUI() {
        setLayout(new BorderLayout(10, 10));

        // 顶部控制栏：选择图片 + layer 设置（支持小数，默认 -1）
        JPanel topPanel = new JPanel(new FlowLayout(FlowLayout.LEFT));
        topPanel.setBorder(new EmptyBorder(5, 5, 5, 5));

        JButton selectBtn = new JButton("📂 选择图片");
        selectBtn.addActionListener(e -> selectImage());
        topPanel.add(selectBtn);

        // layer 设置控件（支持小数，默认 -1.0）
        topPanel.add(new JLabel("  layer:"));
        SpinnerNumberModel layerModel = new SpinnerNumberModel(-1.0, -10000.0, 10000.0, 0.1);
        layerSpinner = new JSpinner(layerModel);
        layerSpinner.setPreferredSize(new Dimension(70, 25));
        // 设置编辑器允许小数输入
        JSpinner.NumberEditor editor = new JSpinner.NumberEditor(layerSpinner, "0.0####");
        layerSpinner.setEditor(editor);
        topPanel.add(layerSpinner);

        statusLabel = new JLabel("就绪");
        topPanel.add(statusLabel);

        add(topPanel, BorderLayout.NORTH);

        // 预览区
        previewPanel = new ImagePanel();
        previewPanel.setBorder(BorderFactory.createLineBorder(Color.GRAY));
        JScrollPane previewScroll = new JScrollPane(previewPanel);
        previewScroll.setBorder(BorderFactory.createTitledBorder("图片预览（滚轮缩放，拖拽移动）"));
        add(previewScroll, BorderLayout.CENTER);

        // 右侧面板：进度条、输出、按钮
        JPanel rightPanel = new JPanel(new BorderLayout(5, 5));
        rightPanel.setBorder(new EmptyBorder(5, 5, 5, 5));

        progressBar = new JProgressBar(0, 100);
        progressBar.setStringPainted(true);
        rightPanel.add(progressBar, BorderLayout.NORTH);

        outputArea = new JTextArea(15, 40);
        outputArea.setEditable(false);
        outputArea.setFont(new Font("Monospaced", Font.PLAIN, 12));
        JScrollPane outputScroll = new JScrollPane(outputArea);
        outputScroll.setBorder(BorderFactory.createTitledBorder("HJson 输出 (前100行)"));
        rightPanel.add(outputScroll, BorderLayout.CENTER);

        JPanel btnPanel = new JPanel(new FlowLayout());
        convertBtn = new JButton("⚙️ 转换为 HJson");
        convertBtn.addActionListener(e -> startConversion());
        copyBtn = new JButton("📋 复制到剪贴板");
        copyBtn.addActionListener(e -> copyToClipboard());
        saveBtn = new JButton("💾 保存为 .hjson");
        saveBtn.addActionListener(e -> saveToFile());
        btnPanel.add(convertBtn);
        btnPanel.add(copyBtn);
        btnPanel.add(saveBtn);
        rightPanel.add(btnPanel, BorderLayout.SOUTH);

        add(rightPanel, BorderLayout.EAST);

        convertBtn.setEnabled(false);
        copyBtn.setEnabled(false);
        saveBtn.setEnabled(false);
    }

    private void setupDragDrop() {
        new DropTarget(previewPanel, new DropTargetAdapter() {
            @Override
            public void drop(DropTargetDropEvent dtde) {
                try {
                    dtde.acceptDrop(DnDConstants.ACTION_COPY);
                    @SuppressWarnings("unchecked")
                    List<File> droppedFiles = (List<File>) dtde.getTransferable()
                            .getTransferData(DataFlavor.javaFileListFlavor);
                    if (droppedFiles != null && !droppedFiles.isEmpty()) {
                        File file = droppedFiles.get(0);
                        loadImage(file);
                    }
                    dtde.dropComplete(true);
                } catch (Exception ex) {
                    ex.printStackTrace();
                    dtde.dropComplete(false);
                }
            }
        });
    }

    private void selectImage() {
        JFileChooser chooser = new JFileChooser();
        chooser.setFileFilter(new javax.swing.filechooser.FileNameExtensionFilter(
                "图片文件", "png", "jpg", "jpeg", "bmp", "gif"));
        if (chooser.showOpenDialog(this) == JFileChooser.APPROVE_OPTION) {
            loadImage(chooser.getSelectedFile());
        }
    }

    private void loadImage(File file) {
        try {
            BufferedImage rawImage = ImageIO.read(file);
            if (rawImage == null) throw new IOException("无法读取图片");

            originalImage = new BufferedImage(rawImage.getWidth(), rawImage.getHeight(), BufferedImage.TYPE_INT_ARGB);
            Graphics2D g = originalImage.createGraphics();
            g.drawImage(rawImage, 0, 0, null);
            g.dispose();

            previewPanel.setImage(originalImage);
            statusLabel.setText(String.format("已加载: %s (%dx%d)", file.getName(),
                    originalImage.getWidth(), originalImage.getHeight()));
            convertBtn.setEnabled(true);
            outputArea.setText("");
            generatedHJson = null;
            copyBtn.setEnabled(false);
            saveBtn.setEnabled(false);
            progressBar.setValue(0);
        } catch (Exception e) {
            JOptionPane.showMessageDialog(this, "加载图片失败: " + e.getMessage(), "错误", JOptionPane.ERROR_MESSAGE);
        }
    }

    private boolean checkSymmetric() {
        int width = originalImage.getWidth();
        int height = originalImage.getHeight();
        for (int y = 0; y < height; y++) {
            for (int x = 0; x < width / 2; x++) {
                int left = originalImage.getRGB(x, y);
                int right = originalImage.getRGB(width - 1 - x, y);
                if (left != right) return false;
            }
        }
        return true;
    }

    private static class QuadRegion {
        int x, y, w, h;
        QuadRegion(int x, int y, int w, int h) {
            this.x = x; this.y = y; this.w = w; this.h = h;
        }
    }

    private Integer getUniformColor(BufferedImage img, int rx, int ry, int rw, int rh) {
        Integer firstArgb = null;
        for (int i = 0; i < rw; i++) {
            for (int j = 0; j < rh; j++) {
                int px = rx + i;
                int py = ry + j;
                int argb = img.getRGB(px, py);
                int alpha = (argb >> 24) & 0xFF;
                if (alpha == 0) return null;
                if (firstArgb == null) {
                    firstArgb = argb;
                } else if (firstArgb != argb) {
                    return null;
                }
            }
        }
        return firstArgb;
    }

    private void quadtreeMerge(BufferedImage img, QuadRegion region, List<Block> outBlocks, int fullWidth, int fullHeight) {
        if (region.w <= 0 || region.h <= 0) return;

        if (region.w == region.h) {
            Integer uniformArgb = getUniformColor(img, region.x, region.y, region.w, region.h);
            if (uniformArgb != null) {
                Block b = new Block();
                double cx = region.x + (region.w - 1) / 2.0;
                double cy = region.y + (region.h - 1) / 2.0;
                double worldCx = (cx - (fullWidth - 1) / 2.0) * PIXEL_SIZE;
                double worldCy = ((fullHeight - 1) / 2.0 - cy) * PIXEL_SIZE;
                b.x = worldCx;
                b.y = worldCy;
                double diagonal = Math.sqrt(region.w * region.w + region.h * region.h) * PIXEL_SIZE;
                b.radius = diagonal / 2.0;

                int a = (uniformArgb >> 24) & 0xFF;
                int r = (uniformArgb >> 16) & 0xFF;
                int g = (uniformArgb >> 8) & 0xFF;
                int bb = uniformArgb & 0xFF;
                b.color = String.format("%02X%02X%02X%02X", r, g, bb, a);
                outBlocks.add(b);
                return;
            }
        }

        if (region.w == 1 && region.h == 1) return;

        int halfW = Math.max(1, region.w / 2);
        int halfH = Math.max(1, region.h / 2);
        QuadRegion q1 = new QuadRegion(region.x, region.y, halfW, halfH);
        QuadRegion q2 = new QuadRegion(region.x + halfW, region.y, region.w - halfW, halfH);
        QuadRegion q3 = new QuadRegion(region.x, region.y + halfH, halfW, region.h - halfH);
        QuadRegion q4 = new QuadRegion(region.x + halfW, region.y + halfH, region.w - halfW, region.h - halfH);
        quadtreeMerge(img, q1, outBlocks, fullWidth, fullHeight);
        quadtreeMerge(img, q2, outBlocks, fullWidth, fullHeight);
        quadtreeMerge(img, q3, outBlocks, fullWidth, fullHeight);
        quadtreeMerge(img, q4, outBlocks, fullWidth, fullHeight);
    }

    private void startConversion() {
        if (originalImage == null) {
            JOptionPane.showMessageDialog(this, "请先加载图片");
            return;
        }
        new SwingWorker<Void, Void>() {
            @Override
            protected Void doInBackground() {
                isSymmetric = checkSymmetric();

                int width = originalImage.getWidth();
                int height = originalImage.getHeight();

                int startX = 0;
                if (isSymmetric) {
                    startX = width / 2;   // 只处理右半部分（含中轴线）
                }
                int regionWidth = width - startX;
                QuadRegion fullRegion = new QuadRegion(startX, 0, regionWidth, height);

                blocks = new ArrayList<>();
                quadtreeMerge(originalImage, fullRegion, blocks, width, height);
                totalBlocks = blocks.size();

                // 获取用户设置的 layer 值（浮点数）
                double layerValue = ((Number) layerSpinner.getValue()).doubleValue();
                boolean outputLayer = (Math.abs(layerValue + 1.0) > 1e-9); // 不等于 -1 时输出

                StringBuilder sb = new StringBuilder();
                sb.append("[\n");
                for (Block b : blocks) {
                    sb.append("{\n");
                    sb.append("  type: ShapePart\n");
                    sb.append("  radius: ").append(Double.toString(b.radius)).append("\n");
                    if (isSymmetric) {
                        sb.append("  mirror: \"true\"\n");
                    }
                    sb.append("  sides: 4\n");
                    sb.append("  rotation: 45\n");
                    // 只有 layer != -1 时才输出 layer 字段
                    if (outputLayer) {
                        sb.append("  layer: ").append(Double.toString(layerValue)).append("\n");
                    }
                    sb.append("  x: ").append(Double.toString(b.x)).append("\n");
                    sb.append("  y: ").append(Double.toString(b.y)).append("\n");
                    sb.append("  color: \"").append(b.color).append("\"\n");
                    sb.append("}\n");
                }
                sb.append("]");
                generatedHJson = sb.toString();

                String[] lines = generatedHJson.split("\n");
                StringBuilder preview = new StringBuilder();
                int showLines = Math.min(100, lines.length);
                for (int i = 0; i < showLines; i++) {
                    preview.append(lines[i]).append("\n");
                }
                if (lines.length > 100) preview.append("... (共 ").append(lines.length).append(" 行，仅显示前100行)");
                final String previewText = preview.toString();
                SwingUtilities.invokeLater(() -> outputArea.setText(previewText));

                return null;
            }

            @Override
            protected void done() {
                progressBar.setValue(100);
                String mode = isSymmetric ? "对称 (只生成右侧，x≥0，带mirror)" : "非对称 (全图)";
                statusLabel.setText(String.format("转换完成！共生成 %d 个 ShapePart（%s）", totalBlocks, mode));
                copyBtn.setEnabled(true);
                saveBtn.setEnabled(true);
                JOptionPane.showMessageDialog(ImageToShapePart.this, "转换完成！", "完成", JOptionPane.INFORMATION_MESSAGE);
            }
        }.execute();
    }

    private void copyToClipboard() {
        if (generatedHJson == null) return;
        Toolkit.getDefaultToolkit().getSystemClipboard().setContents(new StringSelection(generatedHJson), null);
        statusLabel.setText("已复制到剪贴板");
    }

    private void saveToFile() {
        if (generatedHJson == null) return;
        JFileChooser chooser = new JFileChooser();
        chooser.setSelectedFile(new File("output_shapepart.hjson"));
        if (chooser.showSaveDialog(this) == JFileChooser.APPROVE_OPTION) {
            File file = chooser.getSelectedFile();
            try (FileWriter fw = new FileWriter(file)) {
                fw.write(generatedHJson);
                statusLabel.setText("已保存至 " + file.getName());
            } catch (IOException e) {
                JOptionPane.showMessageDialog(this, "保存失败: " + e.getMessage(), "错误", JOptionPane.ERROR_MESSAGE);
            }
        }
    }

    public static void main(String[] args) {
        SwingUtilities.invokeLater(() -> {
            try {
                UIManager.setLookAndFeel(UIManager.getSystemLookAndFeelClassName());
            } catch (Exception e) {
                e.printStackTrace();
            }
            new ImageToShapePart().setVisible(true);
        });
    }
}
package io.github.khys.soramoyou;

import android.content.Context;
import android.graphics.Bitmap;
import android.graphics.BitmapFactory;
import android.graphics.Canvas;
import android.graphics.Paint;
import android.graphics.Path;
import android.view.GestureDetector;
import android.view.MotionEvent;
import android.view.ScaleGestureDetector;
import android.view.View;

import java.io.File;
import java.io.FileOutputStream;
import java.io.InputStream;
import java.net.HttpURLConnection;
import java.net.URL;
import java.security.MessageDigest;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.HashSet;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;

/** Minimal slippy-map view: GSI pale base tiles plus optional JMA
 * nowcast overlay, pan/pinch/double-tap, marker or centre pin, and
 * circle/polyline overlays for the typhoon track. Tiles are fetched
 * only for the visible area (4 at a time) and cached in memory and
 * on disk, so radar playback does not refetch. Coordinates are
 * handled in dp; the canvas is scaled by density. */
public class MapView extends View {
    public static final class Circle {
        public final double lat;
        public final double lon;
        public final double radiusKm;
        public final int color;
        public final boolean filled;

        public Circle(double lat, double lon, double radiusKm,
                      int color, boolean filled) {
            this.lat = lat;
            this.lon = lon;
            this.radiusKm = radiusKm;
            this.color = color;
            this.filled = filled;
        }
    }

    public static final class Polyline {
        public final List<double[]> points;
        public final int color;
        public final float widthDp;

        public Polyline(List<double[]> points, int color, float widthDp) {
            this.points = points;
            this.color = color;
            this.widthDp = widthDp;
        }
    }

    public interface CenterListener {
        void onCenterChanged(double lat, double lon);
    }

    private double centerLat = WeatherData.DEFAULT_LAT;
    private double centerLon = WeatherData.DEFAULT_LON;
    private double zoom = 8;
    private double minZoom = 4;
    private double maxZoom = 14;

    private JmaData.RadarFrame radarFrame;
    private boolean showMarker;
    private double markerLat;
    private double markerLon;
    private boolean centerPin;
    private String attribution = "";
    private boolean darkTheme;
    private final List<Circle> circles = new ArrayList<>();
    private final List<Polyline> polylines = new ArrayList<>();
    private CenterListener centerListener;

    private final ScaleGestureDetector scaleDetector;
    private final GestureDetector gestureDetector;
    private float lastX;
    private float lastY;
    private boolean dragging;

    // Tile cache shared across map instances in the process.
    private static final Map<String, Bitmap> MEMORY =
            new LinkedHashMap<String, Bitmap>(64, 0.75f, true) {
                @Override
                protected boolean removeEldestEntry(
                        Map.Entry<String, Bitmap> eldest) {
                    return size() > 160;
                }
            };
    private static final Set<String> IN_FLIGHT = new HashSet<>();
    private static final Map<String, Long> FAILED = new HashMap<>();
    private static final ExecutorService FETCHER =
            Executors.newFixedThreadPool(4);

    public MapView(Context context) {
        super(context);
        setBackgroundColor(0xFFE9EEF2);
        scaleDetector = new ScaleGestureDetector(context,
                new ScaleGestureDetector.SimpleOnScaleGestureListener() {
                    @Override
                    public boolean onScale(ScaleGestureDetector detector) {
                        double factor = detector.getScaleFactor();
                        if (factor > 0) {
                            zoom = clampZoom(
                                    zoom + Math.log(factor) / Math.log(2));
                            invalidate();
                            notifyCenter();
                        }
                        return true;
                    }
                });
        gestureDetector = new GestureDetector(context,
                new GestureDetector.SimpleOnGestureListener() {
                    @Override
                    public boolean onDoubleTap(MotionEvent e) {
                        zoom = clampZoom(zoom + 1);
                        invalidate();
                        notifyCenter();
                        return true;
                    }
                });
        setContentDescription("地図。ドラッグで移動、ピンチで拡大縮小");
    }

    public void setCenter(double lat, double lon, double zoom) {
        centerLat = lat;
        centerLon = lon;
        this.zoom = clampZoom(zoom);
        invalidate();
    }

    public void setZoomRange(double min, double max) {
        minZoom = min;
        maxZoom = max;
        zoom = clampZoom(zoom);
    }

    public double centerLat() {
        return centerLat;
    }

    public double centerLon() {
        return centerLon;
    }

    public double zoom() {
        return zoom;
    }

    public void zoomBy(double delta) {
        zoom = clampZoom(zoom + delta);
        invalidate();
        notifyCenter();
    }

    public void setRadarFrame(JmaData.RadarFrame frame) {
        radarFrame = frame;
        invalidate();
    }

    public void setMarker(double lat, double lon) {
        showMarker = true;
        markerLat = lat;
        markerLon = lon;
        invalidate();
    }

    public void setCenterPin(boolean on) {
        centerPin = on;
        invalidate();
    }

    /** Dark theme: only the chrome follows (empty-tile background and
     * the attribution strip). The map tiles themselves are the
     * published pale map and stay as they are. */
    public void setDarkTheme(boolean dark) {
        if (darkTheme == dark) return;
        darkTheme = dark;
        setBackgroundColor(dark ? 0xFF262B32 : 0xFFE9EEF2);
        invalidate();
    }

    public void setAttribution(String text) {
        attribution = text == null ? "" : text;
        invalidate();
    }

    public void setOverlays(List<Circle> newCircles,
                            List<Polyline> newPolylines) {
        circles.clear();
        if (newCircles != null) circles.addAll(newCircles);
        polylines.clear();
        if (newPolylines != null) polylines.addAll(newPolylines);
        invalidate();
    }

    public void setCenterListener(CenterListener listener) {
        centerListener = listener;
    }

    private double clampZoom(double z) {
        return Math.max(minZoom, Math.min(maxZoom, z));
    }

    private void notifyCenter() {
        if (centerListener != null) {
            centerListener.onCenterChanged(centerLat, centerLon);
        }
    }

    @Override
    public boolean onTouchEvent(MotionEvent event) {
        scaleDetector.onTouchEvent(event);
        gestureDetector.onTouchEvent(event);
        float density = getResources().getDisplayMetrics().density;
        switch (event.getActionMasked()) {
            case MotionEvent.ACTION_DOWN:
                lastX = event.getX();
                lastY = event.getY();
                dragging = true;
                getParent().requestDisallowInterceptTouchEvent(true);
                return true;
            case MotionEvent.ACTION_MOVE:
                if (dragging && event.getPointerCount() == 1
                        && !scaleDetector.isInProgress()) {
                    float dx = (event.getX() - lastX) / density;
                    float dy = (event.getY() - lastY) / density;
                    double cx = DisasterLogic.worldX(centerLon, zoom) - dx;
                    double cy = DisasterLogic.worldY(centerLat, zoom) - dy;
                    centerLon = clamp(DisasterLogic.lonFromWorldX(cx, zoom),
                            -180, 180);
                    centerLat = clamp(DisasterLogic.latFromWorldY(cy, zoom),
                            -80, 80);
                    invalidate();
                    notifyCenter();
                }
                lastX = event.getX();
                lastY = event.getY();
                return true;
            case MotionEvent.ACTION_UP:
            case MotionEvent.ACTION_CANCEL:
                dragging = false;
                getParent().requestDisallowInterceptTouchEvent(false);
                performClick();
                return true;
            default:
                return true;
        }
    }

    @Override
    public boolean performClick() {
        return super.performClick();
    }

    private static double clamp(double v, double lo, double hi) {
        return Math.max(lo, Math.min(hi, v));
    }

    // ---------- drawing ----------

    @Override
    protected void onDraw(Canvas canvas) {
        super.onDraw(canvas);
        float density = getResources().getDisplayMetrics().density;
        canvas.save();
        canvas.scale(density, density);
        float wDp = getWidth() / density;
        float hDp = getHeight() / density;

        int baseZoom = (int) Math.round(zoom);
        baseZoom = Math.max(4, Math.min(14, baseZoom));
        drawTiles(canvas, wDp, hDp, baseZoom, false);
        if (radarFrame != null) {
            drawTiles(canvas, wDp, hDp,
                    DisasterLogic.radarZoom(zoom), true);
        }
        drawOverlays(canvas, wDp, hDp);
        if (showMarker) {
            float[] p = project(markerLat, markerLon, wDp, hDp);
            drawMarker(canvas, p[0], p[1]);
        }
        if (centerPin) {
            drawPin(canvas, wDp / 2, hDp / 2);
        }
        canvas.restore();

        if (!attribution.isEmpty()) {
            Paint bg = new Paint(Paint.ANTI_ALIAS_FLAG);
            bg.setColor(darkTheme ? 0xB31C1F24 : 0xB3FFFFFF);
            Paint text = new Paint(Paint.ANTI_ALIAS_FLAG);
            text.setColor(darkTheme ? 0xFFF2F4F6 : Draw.NAVY);
            text.setTextSize(11 * density);
            float tw = text.measureText(attribution);
            float pad = 6 * density;
            canvas.drawRect(getWidth() - tw - pad * 2,
                    getHeight() - 20 * density, getWidth(),
                    getHeight(), bg);
            canvas.drawText(attribution, getWidth() - tw - pad,
                    getHeight() - 6 * density, text);
        }
    }

    private float[] project(double lat, double lon, float wDp, float hDp) {
        double cx = DisasterLogic.worldX(centerLon, zoom);
        double cy = DisasterLogic.worldY(centerLat, zoom);
        double x = DisasterLogic.worldX(lon, zoom) - cx + wDp / 2.0;
        double y = DisasterLogic.worldY(lat, zoom) - cy + hDp / 2.0;
        return new float[]{(float) x, (float) y};
    }

    private void drawTiles(Canvas canvas, float wDp, float hDp,
                           int tileZoom, boolean radar) {
        double scale = Math.pow(2, zoom - tileZoom);
        float tileDp = (float) (256 * scale);
        double centerTileX =
                DisasterLogic.worldX(centerLon, tileZoom) / 256.0;
        double centerTileY =
                DisasterLogic.worldY(centerLat, tileZoom) / 256.0;
        int tilesX = (int) Math.ceil(wDp / tileDp) + 2;
        int tilesY = (int) Math.ceil(hDp / tileDp) + 2;
        int startX = (int) Math.floor(centerTileX) - tilesX / 2;
        int startY = (int) Math.floor(centerTileY) - tilesY / 2;
        int maxTile = (1 << tileZoom) - 1;
        Paint paint = new Paint(Paint.FILTER_BITMAP_FLAG);
        if (radar) paint.setAlpha(210);
        for (int ty = startY; ty < startY + tilesY; ty++) {
            if (ty < 0 || ty > maxTile) continue;
            for (int tx = startX; tx < startX + tilesX; tx++) {
                int wrappedX = ((tx % (maxTile + 1)) + maxTile + 1)
                        % (maxTile + 1);
                String url = radar
                        ? JmaData.radarTileUrl(radarFrame, tileZoom,
                                wrappedX, ty)
                        : JmaData.baseTileUrl(tileZoom, wrappedX, ty);
                float left = (float) ((tx - centerTileX) * tileDp
                        + wDp / 2.0);
                float top = (float) ((ty - centerTileY) * tileDp
                        + hDp / 2.0);
                Bitmap bmp = tile(url);
                if (bmp != null) {
                    canvas.drawBitmap(bmp, null,
                            new android.graphics.RectF(left, top,
                                    left + tileDp + 0.5f,
                                    top + tileDp + 0.5f), paint);
                } else if (!radar) {
                    Paint empty = new Paint();
                    empty.setColor(darkTheme ? 0xFF262B32 : 0xFFE9EEF2);
                    canvas.drawRect(left, top, left + tileDp,
                            top + tileDp, empty);
                }
            }
        }
    }

    private void drawOverlays(Canvas canvas, float wDp, float hDp) {
        for (Circle circle : circles) {
            if (Double.isNaN(circle.radiusKm) || circle.radiusKm <= 0) {
                continue;
            }
            float[] p = project(circle.lat, circle.lon, wDp, hDp);
            float r = (float) (circle.radiusKm * 1000.0
                    / DisasterLogic.metersPerPixel(circle.lat, zoom));
            Paint paint = new Paint(Paint.ANTI_ALIAS_FLAG);
            if (circle.filled) {
                paint.setStyle(Paint.Style.FILL);
                paint.setColor((circle.color & 0x00FFFFFF) | 0x33000000);
                canvas.drawCircle(p[0], p[1], r, paint);
            }
            paint.setStyle(Paint.Style.STROKE);
            paint.setStrokeWidth(1.6f);
            paint.setColor(circle.color);
            canvas.drawCircle(p[0], p[1], r, paint);
            Paint dot = new Paint(Paint.ANTI_ALIAS_FLAG);
            dot.setColor(circle.color);
            canvas.drawCircle(p[0], p[1], 3.5f, dot);
        }
        for (Polyline line : polylines) {
            if (line.points.size() < 2) continue;
            Paint paint = new Paint(Paint.ANTI_ALIAS_FLAG);
            paint.setStyle(Paint.Style.STROKE);
            paint.setStrokeWidth(line.widthDp);
            paint.setStrokeCap(Paint.Cap.ROUND);
            paint.setStrokeJoin(Paint.Join.ROUND);
            paint.setColor(line.color);
            Path path = new Path();
            for (int i = 0; i < line.points.size(); i++) {
                double[] point = line.points.get(i);
                float[] p = project(point[0], point[1], wDp, hDp);
                if (i == 0) path.moveTo(p[0], p[1]);
                else path.lineTo(p[0], p[1]);
            }
            canvas.drawPath(path, paint);
            for (double[] point : line.points) {
                float[] p = project(point[0], point[1], wDp, hDp);
                Paint dot = new Paint(Paint.ANTI_ALIAS_FLAG);
                dot.setColor(line.color);
                canvas.drawCircle(p[0], p[1], 3f, dot);
            }
        }
    }

    private void drawMarker(Canvas canvas, float x, float y) {
        Paint white = new Paint(Paint.ANTI_ALIAS_FLAG);
        white.setColor(0xFFFFFFFF);
        canvas.drawCircle(x, y, 8f, white);
        Paint red = new Paint(Paint.ANTI_ALIAS_FLAG);
        red.setColor(0xFFB3261E);
        canvas.drawCircle(x, y, 5.5f, red);
    }

    private void drawPin(Canvas canvas, float x, float y) {
        Paint shadow = new Paint(Paint.ANTI_ALIAS_FLAG);
        shadow.setColor(0x33000000);
        canvas.drawCircle(x, y, 5f, shadow);
        Paint pin = new Paint(Paint.ANTI_ALIAS_FLAG);
        pin.setColor(0xFFB3261E);
        Path path = new Path();
        path.moveTo(x, y);
        path.cubicTo(x - 13, y - 16, x - 11, y - 34, x, y - 34);
        path.cubicTo(x + 11, y - 34, x + 13, y - 16, x, y);
        path.close();
        canvas.drawPath(path, pin);
        Paint hole = new Paint(Paint.ANTI_ALIAS_FLAG);
        hole.setColor(0xFFFFFFFF);
        canvas.drawCircle(x, y - 23, 5.5f, hole);
    }

    // ---------- tile loading ----------

    private Bitmap tile(String url) {
        synchronized (MEMORY) {
            Bitmap bmp = MEMORY.get(url);
            if (bmp != null) return bmp;
        }
        Long failedAt;
        synchronized (FAILED) {
            failedAt = FAILED.get(url);
        }
        if (failedAt != null
                && System.currentTimeMillis() - failedAt < 60000) {
            return null;
        }
        synchronized (IN_FLIGHT) {
            if (IN_FLIGHT.contains(url)) return null;
            IN_FLIGHT.add(url);
        }
        Context app = getContext().getApplicationContext();
        FETCHER.execute(() -> {
            Bitmap bmp = loadTile(app, url);
            synchronized (IN_FLIGHT) {
                IN_FLIGHT.remove(url);
            }
            if (bmp != null) {
                synchronized (MEMORY) {
                    MEMORY.put(url, bmp);
                }
                postInvalidate();
            } else {
                synchronized (FAILED) {
                    FAILED.put(url, System.currentTimeMillis());
                }
            }
        });
        return null;
    }

    private static Bitmap loadTile(Context ctx, String url) {
        File dir = new File(ctx.getCacheDir(), "maptiles");
        File file = new File(dir, md5(url) + ".png");
        if (file.exists() && file.length() > 0) {
            Bitmap bmp = BitmapFactory.decodeFile(file.getPath());
            if (bmp != null) return bmp;
        }
        HttpURLConnection conn = null;
        try {
            conn = (HttpURLConnection) new URL(url).openConnection();
            conn.setConnectTimeout(8000);
            conn.setReadTimeout(8000);
            conn.setRequestProperty("User-Agent", "Soramoyou/0.8");
            int status = conn.getResponseCode();
            if (status < 200 || status >= 300) return null;
            byte[] bytes;
            try (InputStream in = conn.getInputStream()) {
                java.io.ByteArrayOutputStream out =
                        new java.io.ByteArrayOutputStream();
                byte[] buf = new byte[8192];
                int n;
                while ((n = in.read(buf)) >= 0) out.write(buf, 0, n);
                bytes = out.toByteArray();
            }
            Bitmap bmp = BitmapFactory.decodeByteArray(
                    bytes, 0, bytes.length);
            if (bmp != null) {
                dir.mkdirs();
                try (FileOutputStream out = new FileOutputStream(file)) {
                    out.write(bytes);
                } catch (Exception ignored) {
                }
                prune(dir);
            }
            return bmp;
        } catch (Exception e) {
            return null;
        } finally {
            if (conn != null) conn.disconnect();
        }
    }

    private static void prune(File dir) {
        File[] files = dir.listFiles();
        if (files == null || files.length <= 600) return;
        java.util.Arrays.sort(files,
                (a, b) -> Long.compare(a.lastModified(),
                        b.lastModified()));
        for (int i = 0; i < files.length - 500; i++) {
            files[i].delete();
        }
    }

    private static String md5(String s) {
        try {
            MessageDigest digest = MessageDigest.getInstance("MD5");
            byte[] hash = digest.digest(
                    s.getBytes(java.nio.charset.StandardCharsets.UTF_8));
            StringBuilder sb = new StringBuilder();
            for (byte b : hash) sb.append(String.format("%02x", b));
            return sb.toString();
        } catch (Exception e) {
            return Integer.toHexString(s.hashCode());
        }
    }
}

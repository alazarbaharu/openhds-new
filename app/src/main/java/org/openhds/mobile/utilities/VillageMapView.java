package org.openhds.mobile.utilities;

import java.util.ArrayList;
import java.util.List;
import java.util.Locale;

import android.content.Context;
import android.graphics.Bitmap;
import android.graphics.Canvas;
import android.graphics.Color;
import android.graphics.Paint;
import android.graphics.Rect;
import android.graphics.RectF;
import android.view.GestureDetector;
import android.view.MotionEvent;
import android.view.ScaleGestureDetector;
import android.view.View;

/**
 * A map that works without internet: house points drawn on a Web Mercator
 * plane, over an optional offline map file ({@link MbTiles}). Pinch or double
 * tap to zoom, drag to move, tap a house to choose it.
 */
public class VillageMapView extends View {

	/** A point on the map. */
	public static class Point {
		public final String id, label;
		public final double lat, lng;
		public final boolean done;

		public Point(String id, String label, double lat, double lng, boolean done) {
			this.id = id;
			this.label = label;
			this.lat = lat;
			this.lng = lng;
			this.done = done;
		}
	}

	public interface Listener {
		void onPointSelected(Point p);
	}

	private static final double MAX_LAT = 85.05112878;
	private final List<Point> points = new ArrayList<Point>();
	private MbTiles tiles;
	private Listener listener;
	private Point selected;
	private double myLat = Double.NaN, myLng, myAccuracy;

	/** Map centre in Mercator units (0..1) and the zoom level (fractional). */
	private double cx = 0.5, cy = 0.5, zoom = 3;
	private boolean fitted;

	private final Paint todo = new Paint(Paint.ANTI_ALIAS_FLAG);
	private final Paint done = new Paint(Paint.ANTI_ALIAS_FLAG);
	private final Paint ring = new Paint(Paint.ANTI_ALIAS_FLAG);
	private final Paint label = new Paint(Paint.ANTI_ALIAS_FLAG);
	private final Paint labelHalo = new Paint(Paint.ANTI_ALIAS_FLAG);
	private final Paint me = new Paint(Paint.ANTI_ALIAS_FLAG);
	private final Paint meArea = new Paint(Paint.ANTI_ALIAS_FLAG);
	private final Paint grid = new Paint();
	private final Paint tilePaint = new Paint(Paint.FILTER_BITMAP_FLAG);
	private final Paint scaleText = new Paint(Paint.ANTI_ALIAS_FLAG);
	private final Paint scaleLine = new Paint(Paint.ANTI_ALIAS_FLAG);
	private final float density;

	private final ScaleGestureDetector scaler;
	private final GestureDetector gestures;

	public VillageMapView(Context c) {
		super(c);
		density = c.getResources().getDisplayMetrics().density;
		todo.setColor(0xFFE8710A);
		done.setColor(0xFF2E9E4F);
		ring.setColor(Color.WHITE);
		ring.setStyle(Paint.Style.STROKE);
		ring.setStrokeWidth(2 * density);
		label.setColor(0xFF1B1B1B);
		label.setTextSize(12 * density);
		labelHalo.set(label);
		labelHalo.setColor(Color.WHITE);
		labelHalo.setStyle(Paint.Style.STROKE);
		labelHalo.setStrokeWidth(3 * density);
		me.setColor(0xFF1A73E8);
		meArea.setColor(0x331A73E8);
		grid.setColor(0xFFDCE3E6);
		grid.setStrokeWidth(1);
		scaleText.setColor(0xFF1B1B1B);
		scaleText.setTextSize(11 * density);
		scaleLine.setColor(0xFF1B1B1B);
		scaleLine.setStrokeWidth(2 * density);
		setBackgroundColor(0xFFF1F4F5);

		scaler = new ScaleGestureDetector(c, new ScaleGestureDetector.SimpleOnScaleGestureListener() {
			@Override
			public boolean onScale(ScaleGestureDetector d) {
				zoomAround(Math.log(d.getScaleFactor()) / Math.log(2), d.getFocusX(), d.getFocusY());
				return true;
			}
		});
		gestures = new GestureDetector(c, new GestureDetector.SimpleOnGestureListener() {
			@Override
			public boolean onDown(MotionEvent e) {
				return true;
			}

			@Override
			public boolean onScroll(MotionEvent e1, MotionEvent e2, float dx, float dy) {
				double world = worldSize();
				cx += dx / world;
				cy = clamp(cy + dy / world, 0, 1);
				invalidate();
				return true;
			}

			@Override
			public boolean onDoubleTap(MotionEvent e) {
				zoomAround(1, e.getX(), e.getY());
				return true;
			}

			@Override
			public boolean onSingleTapConfirmed(MotionEvent e) {
				Point p = nearest(e.getX(), e.getY(), 24 * density);
				selected = p;
				invalidate();
				if (listener != null) {
					listener.onPointSelected(p);
				}
				return true;
			}
		});
	}

	public void setListener(Listener l) {
		listener = l;
	}

	public void setPoints(List<Point> list) {
		points.clear();
		points.addAll(list);
		fitted = false;
		invalidate();
	}

	public void setTiles(MbTiles t) {
		tiles = t;
		invalidate();
	}

	public void setMyLocation(double lat, double lng, double accuracy) {
		myLat = lat;
		myLng = lng;
		myAccuracy = accuracy;
		invalidate();
	}

	public void select(Point p) {
		selected = p;
		invalidate();
	}

	public void zoomBy(double steps) {
		zoomAround(steps, getWidth() / 2f, getHeight() / 2f);
	}

	/** Centres on the tablet's position, if known. */
	public boolean centreOnMe() {
		if (Double.isNaN(myLat)) {
			return false;
		}
		cx = mx(myLng);
		cy = my(myLat);
		zoom = Math.max(zoom, 17);
		invalidate();
		return true;
	}

	/** Shows every house (or the map file's area when there are none). */
	public void fitAll() {
		double minX = 1, minY = 1, maxX = 0, maxY = 0;
		int n = 0;
		for (Point p : points) {
			double x = mx(p.lng), y = my(p.lat);
			minX = Math.min(minX, x);
			maxX = Math.max(maxX, x);
			minY = Math.min(minY, y);
			maxY = Math.max(maxY, y);
			n++;
		}
		if (n == 0 && tiles != null && tiles.bounds != null) {
			minX = mx(tiles.bounds[0]);
			maxX = mx(tiles.bounds[2]);
			minY = my(tiles.bounds[3]);
			maxY = my(tiles.bounds[1]);
			n = 2;
		}
		if (n == 0 || getWidth() == 0) {
			return;
		}
		cx = (minX + maxX) / 2;
		cy = (minY + maxY) / 2;
		double span = Math.max(maxX - minX, maxY - minY);
		double px = Math.min(getWidth(), getHeight()) - 64 * density;
		zoom = span <= 0 ? 17 : clamp(Math.log(px / (256 * span)) / Math.log(2), 2, 19);
		fitted = true;
		invalidate();
	}

	// ---------------- projection ----------------

	static double mx(double lng) {
		return (lng + 180) / 360;
	}

	static double my(double lat) {
		double l = Math.toRadians(clamp(lat, -MAX_LAT, MAX_LAT));
		return (1 - Math.log(Math.tan(l) + 1 / Math.cos(l)) / Math.PI) / 2;
	}

	private double worldSize() {
		return 256 * density * Math.pow(2, zoom);
	}

	private float sx(double x) {
		return (float) ((x - cx) * worldSize() + getWidth() / 2.0);
	}

	private float sy(double y) {
		return (float) ((y - cy) * worldSize() + getHeight() / 2.0);
	}

	private void zoomAround(double steps, float fx, float fy) {
		double world = worldSize();
		double wx = cx + (fx - getWidth() / 2.0) / world;
		double wy = cy + (fy - getHeight() / 2.0) / world;
		zoom = clamp(zoom + steps, 2, 21);
		world = worldSize();
		cx = wx - (fx - getWidth() / 2.0) / world;
		cy = wy - (fy - getHeight() / 2.0) / world;
		invalidate();
	}

	private static double clamp(double v, double lo, double hi) {
		return Math.max(lo, Math.min(hi, v));
	}

	private Point nearest(float x, float y, float within) {
		Point best = null;
		double bestD = within * within;
		for (Point p : points) {
			double dx = sx(mx(p.lng)) - x, dy = sy(my(p.lat)) - y;
			double d = dx * dx + dy * dy;
			if (d <= bestD) {
				bestD = d;
				best = p;
			}
		}
		return best;
	}

	// ---------------- drawing ----------------

	@Override
	public boolean onTouchEvent(MotionEvent e) {
		scaler.onTouchEvent(e);
		if (!scaler.isInProgress()) {
			gestures.onTouchEvent(e);
		}
		return true;
	}

	@Override
	protected void onSizeChanged(int w, int h, int ow, int oh) {
		super.onSizeChanged(w, h, ow, oh);
		if (!fitted) {
			fitAll();
		}
	}

	@Override
	protected void onDraw(Canvas canvas) {
		if (!fitted) {
			fitAll();
		}
		if (tiles != null) {
			drawTiles(canvas);
		} else {
			drawGrid(canvas);
		}
		if (!Double.isNaN(myLat)) {
			float x = sx(mx(myLng)), y = sy(my(myLat));
			double metersPerPx = metersPerPixel();
			float r = (float) Math.min(2000, myAccuracy / metersPerPx);
			if (r > 8 * density) {
				canvas.drawCircle(x, y, r, meArea);
			}
			canvas.drawCircle(x, y, 9 * density, ring);
			canvas.drawCircle(x, y, 8 * density, me);
		}
		float radius = (float) clamp((zoom - 12) * 1.4, 4, 9) * density;
		boolean labels = zoom >= 17.5;
		for (Point p : points) {
			float x = sx(mx(p.lng)), y = sy(my(p.lat));
			if (x < -50 || y < -50 || x > getWidth() + 50 || y > getHeight() + 50) {
				continue;
			}
			canvas.drawCircle(x, y, radius, p.done ? done : todo);
			canvas.drawCircle(x, y, radius, ring);
			if (labels && p.label != null) {
				canvas.drawText(p.label, x + radius + 3 * density, y + 4 * density, labelHalo);
				canvas.drawText(p.label, x + radius + 3 * density, y + 4 * density, label);
			}
		}
		if (selected != null) {
			float x = sx(mx(selected.lng)), y = sy(my(selected.lat));
			Paint sel = new Paint(ring);
			sel.setColor(0xFF1F6F78);
			sel.setStrokeWidth(3 * density);
			canvas.drawCircle(x, y, radius + 6 * density, sel);
		}
		drawScale(canvas);
	}

	private void drawGrid(Canvas canvas) {
		// A plain grid (about 100 m at village zoom), so movement and scale are visible.
		double world = worldSize();
		double stepWorld = Math.pow(2, Math.floor(Math.log(world / (96 * density)) / Math.log(2)));
		double step = world / stepWorld;
		double startX = (getWidth() / 2.0 - cx * world) % step;
		double startY = (getHeight() / 2.0 - cy * world) % step;
		for (double x = startX; x < getWidth(); x += step) {
			canvas.drawLine((float) x, 0, (float) x, getHeight(), grid);
		}
		for (double y = startY; y < getHeight(); y += step) {
			canvas.drawLine(0, (float) y, getWidth(), (float) y, grid);
		}
	}

	private final Rect src = new Rect();
	private final RectF dst = new RectF();

	private void drawTiles(Canvas canvas) {
		// Past the file's most detailed level, its tiles are enlarged.
		int tz = (int) clamp(Math.round(zoom), tiles.minZoom, tiles.maxZoom);
		int n = 1 << tz;
		double tileWorld = worldSize() / n; // on-screen size of one tile
		double leftWorld = cx - getWidth() / 2.0 / worldSize();
		double topWorld = cy - getHeight() / 2.0 / worldSize();
		int x0 = (int) Math.floor(leftWorld * n), y0 = (int) Math.floor(topWorld * n);
		int x1 = (int) Math.floor((leftWorld + getWidth() / worldSize()) * n);
		int y1 = (int) Math.floor((topWorld + getHeight() / worldSize()) * n);
		if ((x1 - x0 + 1) * (y1 - y0 + 1) > 120) {
			drawGrid(canvas); // zoomed far out of the file's range
			return;
		}
		drawGrid(canvas);
		for (int ty = Math.max(0, y0); ty <= Math.min(n - 1, y1); ty++) {
			for (int tx = x0; tx <= x1; tx++) {
				int wx = ((tx % n) + n) % n;
				Bitmap b = tiles.tile(tz, wx, ty);
				if (b == null) {
					continue;
				}
				float left = sx((double) tx / n), top = sy((double) ty / n);
				src.set(0, 0, b.getWidth(), b.getHeight());
				dst.set(left, top, (float) (left + tileWorld), (float) (top + tileWorld));
				canvas.drawBitmap(b, src, dst, tilePaint);
			}
		}
	}

	private double metersPerPixel() {
		double lat = Math.toDegrees(Math.atan(Math.sinh(Math.PI * (1 - 2 * cy))));
		return 40075016.686 * Math.cos(Math.toRadians(lat)) / worldSize();
	}

	private void drawScale(Canvas canvas) {
		double mpp = metersPerPixel();
		double target = 100 * density * mpp;
		double[] nice = { 1, 2, 5, 10, 20, 50, 100, 200, 500, 1000, 2000, 5000, 10000, 20000, 50000, 100000 };
		double m = nice[0];
		for (double v : nice) {
			if (v <= target) {
				m = v;
			}
		}
		float len = (float) (m / mpp);
		float x = 12 * density, y = getHeight() - 14 * density;
		canvas.drawLine(x, y, x + len, y, scaleLine);
		canvas.drawLine(x, y - 5 * density, x, y, scaleLine);
		canvas.drawLine(x + len, y - 5 * density, x + len, y, scaleLine);
		String t = m >= 1000 ? String.format(Locale.US, "%.0f km", m / 1000) : String.format(Locale.US, "%.0f m", m);
		canvas.drawText(t, x, y - 8 * density, scaleText);
	}
}

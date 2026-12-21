/*
 * SimplyHTML, a word processor based on Java, HTML and CSS
 * Copyright (C) 2002 Ulrich Hilger
 * Copyright (C) 2006 Karsten Pawlik
 * Copyright (C) 2006 Dimitri Polivaev
 *
 * Modified by Durant Schoon, 2026-12-19: shows the ZPlane splash image and draws
 * the version in ZPlane ink.
 * Modified by Durant Schoon, 2026-12-19: draws "ZPlane <zplane_version>" and "based on
 * Freeplane <version>" in Georgia, whose period reads as a dot at this size.
 * Modified by Durant Schoon, 2026-12-21: the splash's top edge sits on the screen's
 * vertical centre (x stays centred), its bottom kept on the screen.
 *
 * This program is free software; you can redistribute it and/or
 * modify it under the terms of the GNU General Public License
 * as published by the Free Software Foundation; either version 2
 * of the License, or (at your option) any later version.
 *
 * This program is distributed in the hope that it will be useful,
 * but WITHOUT ANY WARRANTY; without even the implied warranty of
 * MERCHANTABILITY or FITNESS FOR A PARTICULAR PURPOSE.  See the
 * GNU General Public License for more details.
 *
 * You should have received a copy of the GNU General Public License
 * along with this program; if not, write to the Free Software
 * Foundation, Inc., 51 Franklin Street, Fifth Floor, Boston, MA 02110-1301 USA.
 */
package org.freeplane.main.application;

import java.awt.Color;
import java.awt.Dimension;
import java.awt.Font;
import java.awt.Graphics;
import java.awt.Graphics2D;
import java.awt.GraphicsConfiguration;
import java.awt.GraphicsDevice;
import java.awt.GraphicsDevice.WindowTranslucency;
import java.awt.RenderingHints;
import java.awt.Toolkit;
import java.net.URL;

import javax.swing.ImageIcon;
import javax.swing.JComponent;
import javax.swing.JFrame;
import javax.swing.JWindow;

import org.freeplane.core.resources.ResourceController;
import org.freeplane.core.util.FreeplaneVersion;

public class FreeplaneSplashModern extends JWindow {
	/**
	 *
	 */
	private static final long serialVersionUID = 1L;
	private static final String FREEPLANE_SPLASH_PNG = "/images/ZPlane_splash.png";
	private static final String SPLASH_TEXT_FONT_FAMILY = "Georgia";
	private static final Color ZPLANE_INK = new Color(0x21, 0x1e, 0x1a);
	private static final Color ZPLANE_PAPER = new Color(0xf6, 0xf1, 0xe7);
	private static final int BASED_ON_LINE_X = 222;
	private static final int BASED_ON_LINE_BASELINE = 184;

	public FreeplaneSplashModern(final JFrame frame) {
		super(frame);
		splashResource = ResourceController.getResourceController().getResource(FREEPLANE_SPLASH_PNG);
		splashImage = new ImageIcon(splashResource);
		GraphicsConfiguration gc = getGraphicsConfiguration();
        GraphicsDevice gd = gc.getDevice();
        int alpha = gd.isWindowTranslucencySupported(WindowTranslucency.PERPIXEL_TRANSLUCENT) ? 0 : 255;
		setBackground(new Color(40, 75, 144, alpha));
		final Dimension screenSize = Toolkit.getDefaultToolkit().getScreenSize();
		final Dimension labelSize = new Dimension(splashImage.getIconWidth(), splashImage.getIconHeight());
		final int topOnVerticalCentre = screenSize.height / 2;
		final int topKeepingBottomOnScreen = screenSize.height - labelSize.height;
		setLocation(screenSize.width / 2 - (labelSize.width / 2), Math.min(topOnVerticalCentre, topKeepingBottomOnScreen));
		setSize(labelSize);
	}

	private final ImageIcon splashImage;
	private final URL splashResource;

	@Override
	public void paint(final Graphics g) {
		final Graphics2D g2 = (Graphics2D) g;
		splashImage.paintIcon(this, g2, 0, 0);
		final String splashResourceType = splashResource.getProtocol();
		final String classResourceType = getClass().getResource(FreeplaneSplashModern.class.getSimpleName() + ".class").getProtocol();
		if(! splashResourceType.equals(classResourceType))
			return;
		g2.setRenderingHint(RenderingHints.KEY_TEXT_ANTIALIASING, RenderingHints.VALUE_TEXT_ANTIALIAS_ON);
		final FreeplaneVersion version = FreeplaneVersion.getVersion();
		final String versionString = "ZPlane " + ResourceController.getResourceController().getProperty("zplane_version");
		g2.setColor(ZPLANE_INK);
		g2.setFont(new Font(SPLASH_TEXT_FONT_FAMILY, Font.PLAIN, 20));
		int versionStringWidth = g2.getFontMetrics().stringWidth(versionString);
		int distanceToRightEdge = 48;
		final int xCoordinate = splashImage.getIconWidth() - versionStringWidth - distanceToRightEdge;
		final int yCoordinate = 28;
		g2.drawString(versionString, xCoordinate, yCoordinate);
		paintBasedOnLine(g2, "based on Freeplane " + getVersionText(version));
	}

	private void paintBasedOnLine(final Graphics2D g2, final String basedOnText) {
		g2.setColor(ZPLANE_PAPER);
		g2.fillRect(BASED_ON_LINE_X - 4, BASED_ON_LINE_BASELINE - 26, splashImage.getIconWidth() - BASED_ON_LINE_X - 12, 42);
		g2.setColor(ZPLANE_INK);
		g2.setFont(new Font(SPLASH_TEXT_FONT_FAMILY, Font.ITALIC, 22));
		g2.drawString(basedOnText, BASED_ON_LINE_X, BASED_ON_LINE_BASELINE);
	}

	private String getVersionText(final FreeplaneVersion version) {
	    final String freeplaneNumber = version.numberToString();
		final String status = version.getType().toLowerCase();
		if("".equals(status))
			return freeplaneNumber;
		else{
			final String versionString = freeplaneNumber + " " + status;
			return versionString;
		}
    }

	@Override
	public void setVisible(final boolean b) {
		super.setVisible(b);
		if (b) {
			paintImmediately();
		}
	}

	public void paintImmediately() {
	    ((JComponent) getRootPane()).paintImmediately(0, 0, getWidth(), getHeight());
    }
}

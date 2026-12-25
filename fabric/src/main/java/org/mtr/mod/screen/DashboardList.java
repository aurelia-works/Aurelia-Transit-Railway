package org.mtr.mod.screen;

import net.minecraft.client.gui.DrawContext;
import org.mtr.atr.mixin.GraphicsHolderDrawContext;
import org.mtr.aurelia.client.ui.AureliaChrome;
import org.mtr.aurelia.client.ui.AureliaFont;
import org.mtr.aurelia.client.ui.AureliaPalette;
import org.mtr.aurelia.client.ui.AureliaUi;
import org.mtr.aurelia.client.ui.OptionList;
import org.mtr.libraries.it.unimi.dsi.fastutil.ints.Int2ObjectAVLTreeMap;
import org.mtr.libraries.it.unimi.dsi.fastutil.objects.ObjectArrayList;
import org.mtr.libraries.it.unimi.dsi.fastutil.objects.ObjectSet;
import org.mtr.mapping.holder.ClickableWidget;
import org.mtr.mapping.holder.Identifier;
import org.mtr.mapping.holder.MathHelper;
import org.mtr.mapping.holder.Screen;
import org.mtr.mapping.mapper.GraphicsHolder;
import org.mtr.mapping.mapper.GuiDrawing;
import org.mtr.mapping.mapper.TextFieldWidgetExtension;
import org.mtr.mapping.mapper.TexturedButtonWidgetExtension;
import org.mtr.mapping.tool.TextCase;
import org.mtr.mod.client.IDrawing;
import org.mtr.mod.client.MinecraftClientData;
import org.mtr.mod.data.IGui;
import org.mtr.mod.generated.lang.TranslationProvider;

import javax.annotation.Nullable;
import java.util.Collections;
import java.util.List;
import java.util.Locale;
import java.util.function.Consumer;
import java.util.function.Supplier;

public class DashboardList implements IGui {

	public int x;
	public int y;
	public int width;
	public int height;

	private final TextFieldWidgetExtension textFieldSearch;

	private final TexturedButtonWidgetExtension buttonPrevPage;
	private final TexturedButtonWidgetExtension buttonNextPage;

	private final TexturedButtonWidgetExtension buttonFind;
	private final TexturedButtonWidgetExtension buttonDrawArea;
	private final TexturedButtonWidgetExtension buttonEdit;
	private final TexturedButtonWidgetExtension buttonUp;
	private final TexturedButtonWidgetExtension buttonDown;
	private final TexturedButtonWidgetExtension buttonAdd;
	private final TexturedButtonWidgetExtension buttonDelete;

	/** Homes and Landmarks draw in this panel, so the search box, pager and row buttons stay out of the way. */
	private boolean chromeHidden;

	private final Supplier<String> getSearch;
	private final Consumer<String> setSearch;

	private ObjectArrayList<DashboardListItem> dataSorted = new ObjectArrayList<>();
	private final Int2ObjectAVLTreeMap<DashboardListItem> dataFiltered = new Int2ObjectAVLTreeMap<>();
	/** The keys of {@link #dataFiltered} in order, rebuilt with it in {@link #tick()} so a frame does not copy and sort them per row. */
	private int[] filteredKeys = new int[0];
	private int hoverIndex, page, totalPages;

	private boolean hasFind;
	private boolean hasDrawArea;
	private boolean hasEdit;
	private boolean hasSort;
	private boolean hasAdd;
	private boolean hasDelete;

	private static final int TOP_OFFSET = SQUARE_SIZE + TEXT_FIELD_PADDING;

	public <T> DashboardList(@Nullable Callback onFind, @Nullable Callback onDrawArea, @Nullable Callback onEdit, @Nullable Runnable onSort, @Nullable Callback onAdd, @Nullable Callback onDelete, @Nullable Supplier<List<T>> getList, Supplier<String> getSearch, Consumer<String> setSearch) {
		this(onFind, onDrawArea, onEdit, onSort, onAdd, onDelete, getList, getSearch, setSearch, true);
	}

	public <T> DashboardList(@Nullable Callback onFind, @Nullable Callback onDrawArea, @Nullable Callback onEdit, @Nullable Runnable onSort, @Nullable Callback onAdd, @Nullable Callback onDelete, @Nullable Supplier<List<T>> getList, Supplier<String> getSearch, Consumer<String> setSearch, boolean playSound) {
		this.getSearch = getSearch;
		this.setSearch = setSearch;
		textFieldSearch = new TextFieldWidgetExtension(0, 0, 0, SQUARE_SIZE, 256, TextCase.DEFAULT, null, TranslationProvider.GUI_MTR_SEARCH.getString());
		buttonPrevPage = TexturedButtonWidgetHelper.create(0, 0, 0, SQUARE_SIZE, new Identifier("textures/gui/sprites/mtr/icon_left.png"), new Identifier("textures/gui/sprites/mtr/icon_left_highlighted.png"), button -> setPage(page - 1));
		buttonNextPage = TexturedButtonWidgetHelper.create(0, 0, 0, SQUARE_SIZE, new Identifier("textures/gui/sprites/mtr/icon_right.png"), new Identifier("textures/gui/sprites/mtr/icon_right_highlighted.png"), button -> setPage(page + 1));
		buttonFind = new WidgetSilentImageButton(0, 0, 0, SQUARE_SIZE, new Identifier("textures/gui/sprites/mtr/icon_find.png"), new Identifier("textures/gui/sprites/mtr/icon_find_highlighted.png"), button -> onClick(onFind), playSound);
		buttonDrawArea = TexturedButtonWidgetHelper.create(0, 0, 0, SQUARE_SIZE, new Identifier("textures/gui/sprites/mtr/icon_draw_area.png"), new Identifier("textures/gui/sprites/mtr/icon_draw_area_highlighted.png"), button -> onClick(onDrawArea));
		buttonEdit = TexturedButtonWidgetHelper.create(0, 0, 0, SQUARE_SIZE, new Identifier("textures/gui/sprites/mtr/icon_edit.png"), new Identifier("textures/gui/sprites/mtr/icon_edit_highlighted.png"), button -> onClick(onEdit));
		buttonUp = TexturedButtonWidgetHelper.create(0, 0, 0, SQUARE_SIZE, new Identifier("textures/gui/sprites/mtr/icon_up.png"), new Identifier("textures/gui/sprites/mtr/icon_up_highlighted.png"), button -> {
			if (getList != null) {
				onUp(getList);
			}
			if (onSort != null) {
				onSort.run();
			}
		});
		buttonDown = TexturedButtonWidgetHelper.create(0, 0, 0, SQUARE_SIZE, new Identifier("textures/gui/sprites/mtr/icon_down.png"), new Identifier("textures/gui/sprites/mtr/icon_down_highlighted.png"), button -> {
			if (getList != null) {
				onDown(getList);
			}
			if (onSort != null) {
				onSort.run();
			}
		});
		buttonAdd = TexturedButtonWidgetHelper.create(0, 0, 0, SQUARE_SIZE, new Identifier("textures/gui/sprites/mtr/icon_add.png"), new Identifier("textures/gui/sprites/mtr/icon_add_highlighted.png"), button -> onClick(onAdd));
		buttonDelete = TexturedButtonWidgetHelper.create(0, 0, 0, SQUARE_SIZE, new Identifier("textures/gui/sprites/mtr/icon_delete.png"), new Identifier("textures/gui/sprites/mtr/icon_delete_highlighted.png"), button -> onClick(onDelete));
	}

	public void init(Consumer<ClickableWidget> addDrawableChild) {
		IDrawing.setPositionAndWidth(buttonPrevPage, x, y + TEXT_FIELD_PADDING / 2, SQUARE_SIZE);
		IDrawing.setPositionAndWidth(buttonNextPage, x + SQUARE_SIZE * 3, y + TEXT_FIELD_PADDING / 2, SQUARE_SIZE);
		IDrawing.setPositionAndWidth(textFieldSearch, x + SQUARE_SIZE * 4 + TEXT_FIELD_PADDING / 2, y + TEXT_FIELD_PADDING / 2, width - SQUARE_SIZE * 4 - TEXT_FIELD_PADDING);

		textFieldSearch.setChangedListener2(setSearch);
		textFieldSearch.setText2(getSearch.get());

		buttonFind.visible = false;
		buttonDrawArea.visible = false;
		buttonEdit.visible = false;
		buttonUp.visible = false;
		buttonDown.visible = false;
		buttonAdd.visible = false;
		buttonDelete.visible = false;

		addDrawableChild.accept(new ClickableWidget(buttonPrevPage));
		addDrawableChild.accept(new ClickableWidget(buttonNextPage));

		addDrawableChild.accept(new ClickableWidget(buttonFind));
		addDrawableChild.accept(new ClickableWidget(buttonDrawArea));
		addDrawableChild.accept(new ClickableWidget(buttonEdit));
		addDrawableChild.accept(new ClickableWidget(buttonUp));
		addDrawableChild.accept(new ClickableWidget(buttonDown));
		addDrawableChild.accept(new ClickableWidget(buttonAdd));
		addDrawableChild.accept(new ClickableWidget(buttonDelete));

		addDrawableChild.accept(new ClickableWidget(textFieldSearch));
	}

	public void tick() {
		textFieldSearch.tick2();
		buttonPrevPage.setX2(x);
		buttonNextPage.setX2(x + SQUARE_SIZE * 3);
		textFieldSearch.setX2(x + SQUARE_SIZE * 4 + TEXT_FIELD_PADDING / 2);
		textFieldSearch.setWidth2(width - SQUARE_SIZE * 4 - TEXT_FIELD_PADDING);
		if (AureliaUi.active() && !chromeHidden) {
			// nothing to look for in a list that is in sight as a whole
			textFieldSearch.visible = totalPages > 1 || !textFieldSearch.getText2().isEmpty();
		}

		final String text = textFieldSearch.getText2().toLowerCase(Locale.ENGLISH);
		dataFiltered.clear();
		for (int i = 0; i < dataSorted.size(); i++) {
			if (text.isEmpty() || dataSorted.get(i).getName(true).toLowerCase(Locale.ENGLISH).contains(text)) {
				dataFiltered.put(i, dataSorted.get(i));
			}
		}
		// an AVL tree map's keys come out sorted
		filteredKeys = dataFiltered.keySet().toIntArray();

		final int dataSize = dataFiltered.size();
		totalPages = dataSize == 0 ? 1 : (int) Math.ceil((double) dataSize / itemsToShow());
		setPage(page);
	}

	public void setData(ObjectSet<DashboardListItem> dataSet, boolean hasFind, boolean hasDrawArea, boolean hasEdit, boolean hasSort, boolean hasAdd, boolean hasDelete) {
		ObjectArrayList<DashboardListItem> dataList = new ObjectArrayList<>(dataSet);
		Collections.sort(dataList);
		setData(dataList, hasFind, hasDrawArea, hasEdit, hasSort, hasAdd, hasDelete);
	}

	public void setData(ObjectArrayList<DashboardListItem> dataList, boolean hasFind, boolean hasDrawArea, boolean hasEdit, boolean hasSort, boolean hasAdd, boolean hasDelete) {
		dataSorted = new ObjectArrayList<>(dataList);
		this.hasFind = hasFind;
		final boolean hasPermission = MinecraftClientData.hasPermission();
		this.hasDrawArea = hasPermission && hasDrawArea;
		this.hasEdit = hasPermission && hasEdit;
		this.hasSort = hasPermission && hasSort;
		this.hasAdd = hasPermission && hasAdd;
		this.hasDelete = hasPermission && hasDelete;
	}

	public void render(GraphicsHolder graphicsHolder) {
		render(graphicsHolder, true);
	}

	public void render(GraphicsHolder graphicsHolder, boolean formatted) {
		final boolean styled = !chromeHidden && AureliaUi.active();
		if (!styled || totalPages > 1) {
			graphicsHolder.drawCenteredText(String.format("%s/%s", page + 1, totalPages), x + SQUARE_SIZE * 2, y + TEXT_PADDING + TEXT_FIELD_PADDING / 2, styled ? AureliaPalette.TEXT_DIM : ARGB_WHITE);
		}
		final int itemsToShow = itemsToShow();
		for (int i = 0; i < itemsToShow; i++) {
			if (i + itemsToShow * page < dataFiltered.size()) {
				final int drawY = SQUARE_SIZE * i + TEXT_PADDING + TOP_OFFSET;
				final DashboardListItem data = dataFiltered.get(filteredKeys[i + itemsToShow * page]);

				final GuiDrawing guiDrawing = new GuiDrawing(graphicsHolder);
				guiDrawing.beginDrawingRectangle();
				if (styled) {
					final int rowY = y + drawY - TEXT_PADDING;
					final boolean hovered = i == hoverIndex && (buttonFind.visible || buttonEdit.visible || buttonAdd.visible || buttonDelete.visible || buttonDrawArea.visible || buttonUp.visible || buttonDown.visible);
					guiDrawing.finishDrawingRectangle();
					final DrawContext context = ((GraphicsHolderDrawContext) (Object) graphicsHolder).atr$getDrawContext();
					if (hovered) {
						AureliaChrome.smooth(context, x, rowY, width, SQUARE_SIZE, AureliaPalette.RADIUS_SMALL, AureliaPalette.RAISED);
					}
					AureliaChrome.smooth(context, x + 4, rowY + 4, 3, SQUARE_SIZE - 8, 1, ARGB_BLACK | data.getColor(formatted));
					context.drawText(AureliaFont.ui(), OptionList.fitted(AureliaFont.ui(), IGui.formatStationName(data.getName(formatted)), width - 18), x + 13, rowY + 6, AureliaPalette.TEXT, false);
					continue;
				}
				guiDrawing.drawRectangle(x + TEXT_PADDING, y + drawY, x + TEXT_PADDING + TEXT_HEIGHT, y + drawY + TEXT_HEIGHT, ARGB_BLACK | data.getColor(formatted));
				guiDrawing.finishDrawingRectangle();

				final String drawString = IGui.formatStationName(data.getName(formatted));
				final int textStart = TEXT_PADDING * 2 + TEXT_HEIGHT;
				final int textWidth = GraphicsHolder.getTextWidth(drawString);
				final int availableSpace = width - textStart;
				graphicsHolder.push();
				graphicsHolder.translate(x + textStart, 0, 0);
				if (textWidth > availableSpace) {
					graphicsHolder.scale((float) availableSpace / textWidth, 1, 1);
				}
				graphicsHolder.drawText(drawString, 0, y + drawY, ARGB_WHITE, false, GraphicsHolder.getDefaultLight());
				graphicsHolder.pop();
			}
		}
	}

	/** ATR: whether everything fits, so there is no page number in the corner. */
	public boolean isOnePage() {
		return totalPages <= 1;
	}

	/** Hides the search box, pager and row buttons, or shows the search box and pager again. */
	public void setChromeHidden(boolean hidden) {
		chromeHidden = hidden;
		hideRowButtons();
		textFieldSearch.visible = !hidden;
		if (hidden) {
			buttonPrevPage.visible = false;
			buttonNextPage.visible = false;
		} else if (totalPages > 0) {
			setPage(page);
		}
	}

	public void mouseMoved(double mouseX, double mouseY) {
		if (chromeHidden) {
			hideRowButtons();
			return;
		}
		buttonFind.visible = false;
		buttonDrawArea.visible = false;
		buttonEdit.visible = false;
		buttonUp.visible = false;
		buttonDown.visible = false;
		buttonAdd.visible = false;
		buttonDelete.visible = false;

		if (mouseX >= x && mouseX < x + width && mouseY >= y + TOP_OFFSET && mouseY < y + TOP_OFFSET + SQUARE_SIZE * itemsToShow()) {
			hoverIndex = ((int) mouseY - y - TOP_OFFSET) / SQUARE_SIZE;
			final int dataSize = dataFiltered.size();
			final int itemsToShow = itemsToShow();
			final boolean hasSortFiltered = hasSort && dataSize == dataSorted.size();
			if (hoverIndex >= 0 && hoverIndex + page * itemsToShow < dataSize) {
				buttonFind.visible = hasFind;
				buttonDrawArea.visible = hasDrawArea;
				buttonEdit.visible = hasEdit;
				buttonUp.visible = hasSortFiltered;
				buttonDown.visible = hasSortFiltered;
				buttonAdd.visible = hasAdd;
				buttonDelete.visible = hasDelete;

				buttonUp.active = hoverIndex + itemsToShow * page > 0;
				buttonDown.active = hoverIndex + itemsToShow * page < dataSize - 1;

				final int renderOffset = y + hoverIndex * SQUARE_SIZE + TOP_OFFSET;
				IDrawing.setPositionAndWidth(buttonFind, x + width - SQUARE_SIZE * (1 + (hasDelete ? 1 : 0) + (hasAdd ? 1 : 0) + (hasSortFiltered ? 2 : 0) + (hasEdit ? 1 : 0) + (hasDrawArea ? 1 : 0)), renderOffset, SQUARE_SIZE);
				IDrawing.setPositionAndWidth(buttonDrawArea, x + width - SQUARE_SIZE * (1 + (hasDelete ? 1 : 0) + (hasAdd ? 1 : 0) + (hasSortFiltered ? 2 : 0) + (hasEdit ? 1 : 0)), renderOffset, SQUARE_SIZE);
				IDrawing.setPositionAndWidth(buttonEdit, x + width - SQUARE_SIZE * (1 + (hasDelete ? 1 : 0) + (hasAdd ? 1 : 0) + (hasSortFiltered ? 2 : 0)), renderOffset, SQUARE_SIZE);
				IDrawing.setPositionAndWidth(buttonUp, x + width - SQUARE_SIZE * (2 + (hasDelete ? 1 : 0) + (hasAdd ? 1 : 0)), renderOffset, SQUARE_SIZE);
				IDrawing.setPositionAndWidth(buttonDown, x + width - SQUARE_SIZE * (1 + (hasDelete ? 1 : 0) + (hasAdd ? 1 : 0)), renderOffset, SQUARE_SIZE);
				IDrawing.setPositionAndWidth(buttonAdd, x + width - SQUARE_SIZE * (1 + (hasDelete ? 1 : 0)), renderOffset, SQUARE_SIZE);
				IDrawing.setPositionAndWidth(buttonDelete, x + width - SQUARE_SIZE, renderOffset, SQUARE_SIZE);
			}
		}
	}

	public void mouseScrolled(double mouseX, double mouseY, double amount) {
		if (chromeHidden) {
			return;
		}
		if (mouseX >= x && mouseX < x + width && mouseY >= y && mouseY < y + height) {
			setPage(page + (int) Math.signum(-amount));
		}
	}

	public void clearSearch() {
		textFieldSearch.setText2("");
	}

	public int getHoverItemIndex() {
		return keyAtPosition(filteredKeys, hoverIndex + itemsToShow() * page);
	}

	/** ATR: the hovered row's item while its Find button shows, else null. Lets ATR put a button beside the row's own. */
	@Nullable
	public DashboardListItem getHoverItemWithFind() {
		final int index = getHoverItemIndex();
		return buttonFind.visible && index >= 0 && index < dataSorted.size() ? dataSorted.get(index) : null;
	}

	/** ATR: left edge of the hovered row's buttons (its Find button), valid while {@link #getHoverItemWithFind} is not null. */
	public int getRowButtonsX() {
		return buttonFind.getX2();
	}

	/** ATR: top of the hovered row's buttons, valid while {@link #getHoverItemWithFind} is not null. */
	public int getRowButtonsY() {
		return buttonFind.getY2();
	}

	private void setPage(int newPage) {
		page = MathHelper.clamp(newPage, 0, totalPages - 1);
		buttonPrevPage.visible = !chromeHidden && page > 0;
		buttonNextPage.visible = !chromeHidden && page < totalPages - 1;
	}

	private void hideRowButtons() {
		buttonFind.visible = false;
		buttonDrawArea.visible = false;
		buttonEdit.visible = false;
		buttonUp.visible = false;
		buttonDown.visible = false;
		buttonAdd.visible = false;
		buttonDelete.visible = false;
	}

	private void onClick(@Nullable Callback onClick) {
		final int index = getHoverItemIndex();
		if (index >= 0 && index < dataSorted.size() && onClick != null) {
			onClick.accept(dataSorted.get(index), index);
		}
	}

	private <T> void onUp(Supplier<List<T>> getList) {
		if (textFieldSearch.getText2().isEmpty()) {
			final int index = hoverIndex + itemsToShow() * page;
			final List<T> list = getList.get();
			if (Screen.hasShiftDown()) {
				list.add(0, list.remove(index));
			} else {
				final T aboveItem = list.get(index - 1);
				final T thisItem = list.get(index);
				list.set(index - 1, thisItem);
				list.set(index, aboveItem);
			}
		}
	}

	private <T> void onDown(Supplier<List<T>> getList) {
		if (textFieldSearch.getText2().isEmpty()) {
			final int index = hoverIndex + itemsToShow() * page;
			final List<T> list = getList.get();
			if (Screen.hasShiftDown()) {
				list.add(list.remove(index));
			} else {
				final T thisItem = list.get(index);
				final T belowItem = list.get(index + 1);
				list.set(index, belowItem);
				list.set(index + 1, thisItem);
			}
		}
	}

	private int itemsToShow() {
		return (height - TOP_OFFSET) / SQUARE_SIZE;
	}

	/**
	 * The item index (as the callbacks get it) of the list row under the mouse, or -1. The strip at the right where the hover buttons sit is left to those buttons.
	 */
	public int getRowIndexAt(double mouseX, double mouseY) {
		final int position = rowIndexAt(mouseX, mouseY, x, y + TOP_OFFSET, width - (hasFind ? SQUARE_SIZE : 0), SQUARE_SIZE, itemsToShow(), page, dataFiltered.size());
		return keyAtPosition(filteredKeys, position);
	}

	/**
	 * With a search active the rows shown are only some of the items; the callbacks want the item's own index, not its row.
	 */
	public static int keyAtPosition(int[] sortedKeys, int position) {
		return position >= 0 && position < sortedKeys.length ? sortedKeys[position] : -1;
	}

	public static int rowIndexAt(double mouseX, double mouseY, int left, int top, int clickableWidth, int rowHeight, int itemsToShow, int page, int dataSize) {
		if (mouseX < left || mouseX >= left + clickableWidth || mouseY < top || mouseY >= top + (double) rowHeight * itemsToShow) {
			return -1;
		}
		final int index = (int) ((mouseY - top) / rowHeight) + page * itemsToShow;
		return index < dataSize ? index : -1;
	}

	@FunctionalInterface
	public interface Callback {
		void accept(DashboardListItem dashboardListItem, int index);
	}
}

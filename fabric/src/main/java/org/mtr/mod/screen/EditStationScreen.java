package org.mtr.mod.screen;

import org.mtr.aurelia.client.ui.AureliaPalette;
import org.mtr.aurelia.client.ui.AureliaUi;
import org.mtr.core.data.Station;
import org.mtr.core.data.StationExit;
import org.mtr.core.operation.UpdateDataRequest;
import org.mtr.libraries.it.unimi.dsi.fastutil.objects.Object2ObjectOpenHashMap;
import org.mtr.libraries.it.unimi.dsi.fastutil.objects.ObjectArrayList;
import org.mtr.libraries.it.unimi.dsi.fastutil.objects.ObjectOpenHashSet;
import org.mtr.mapping.holder.ClickableWidget;
import org.mtr.mapping.holder.MutableText;
import org.mtr.mapping.mapper.*;
import org.mtr.mapping.tool.TextCase;
import org.mtr.mod.Init;
import org.mtr.mod.InitClient;
import org.mtr.mod.client.IDrawing;
import org.mtr.mod.client.MinecraftClientData;
import org.mtr.mod.generated.lang.TranslationProvider;
import org.mtr.mod.packet.PacketUpdateData;

import javax.annotation.Nullable;
import java.util.Collections;
import java.util.Locale;
import java.util.stream.Collectors;

public class EditStationScreen extends EditNameColorScreenBase<Station> {

	private StationExit editingExit;
	private int editingDestinationIndex;
	private int clickDelay;
	private int bottom;
	private int paneWidth;
	private final MutableText selectExit = TextHelper.translatable("gui.aurelia.editor.select_exit");
	private final MutableText noExits = TextHelper.translatable("gui.aurelia.editor.no_exits");
	private long fareZone;

	private final MutableText stationZoneText = TranslationProvider.GUI_MTR_ZONE.getMutableText();
	private final MutableText exitParentsText = TranslationProvider.GUI_MTR_EXIT_PARENTS.getMutableText();
	private final MutableText exitDestinationsText = TranslationProvider.GUI_MTR_EXIT_DESTINATIONS.getMutableText();

	private final TextFieldWidgetExtension textFieldZone;
	private final TextFieldWidgetExtension textFieldExitParentLetter;
	private final TextFieldWidgetExtension textFieldExitParentNumber;
	private final TextFieldWidgetExtension textFieldExitDestination;

	private final ButtonWidgetExtension buttonAddExitParent;
	private final ButtonWidgetExtension buttonDoneExitParent;
	private final ButtonWidgetExtension buttonAddExitDestination;
	private final ButtonWidgetExtension buttonDoneExitDestination;

	private final DashboardList exitParentList;
	private final DashboardList exitDestinationList;

	private static final int EXIT_PANELS_START = SQUARE_SIZE * 3 + TEXT_FIELD_PADDING + TEXT_PADDING;

	public EditStationScreen(Station station, ScreenExtension previousScreenExtension) {
		super(station, TranslationProvider.GUI_MTR_STATION_NAME, TranslationProvider.GUI_MTR_STATION_COLOR, previousScreenExtension);
		textFieldZone = new TextFieldWidgetExtension(0, 0, 0, SQUARE_SIZE, DashboardScreen.MAX_COLOR_ZONE_LENGTH, TextCase.DEFAULT, "[^-\\d]", null);
		textFieldExitParentLetter = new TextFieldWidgetExtension(0, 0, 0, SQUARE_SIZE, 2, TextCase.UPPER, "[^A-Z]", "A");
		textFieldExitParentNumber = new TextFieldWidgetExtension(0, 0, 0, SQUARE_SIZE, 2, TextCase.DEFAULT, "\\D", "1");
		textFieldExitDestination = new TextFieldWidgetExtension(0, 0, 0, SQUARE_SIZE, 1024, TextCase.DEFAULT, null, null);

		buttonAddExitParent = new ButtonWidgetExtension(0, 0, 0, SQUARE_SIZE, TranslationProvider.GUI_MTR_ADD_EXIT.getMutableText(), button -> checkClickDelay(() -> changeEditingExit(new StationExit(), -1)));
		buttonDoneExitParent = new ButtonWidgetExtension(0, 0, 0, SQUARE_SIZE, TextHelper.translatable("gui.done"), button -> checkClickDelay(this::onDoneExitParent));
		buttonAddExitDestination = new ButtonWidgetExtension(0, 0, 0, SQUARE_SIZE, TranslationProvider.GUI_MTR_ADD_EXIT_DESTINATION.getMutableText(), button -> checkClickDelay(() -> changeEditingExit(editingExit, editingExit == null ? -1 : editingExit.getDestinations().size())));
		buttonDoneExitDestination = new ButtonWidgetExtension(0, 0, 0, SQUARE_SIZE, TextHelper.translatable("gui.done"), button -> checkClickDelay(this::onDoneExitDestination));

		exitParentList = new DashboardList(null, null, this::onEditExitParent, null, null, this::onDeleteExitParent, null, () -> MinecraftClientData.EXIT_PARENTS_SEARCH, text -> MinecraftClientData.EXIT_PARENTS_SEARCH = text);
		exitDestinationList = new DashboardList(null, null, this::onEditExitDestination, this::onSortExitDestination, null, this::onDeleteExitDestination, this::getExitDestinationList, () -> MinecraftClientData.EXIT_DESTINATIONS_SEARCH, text -> MinecraftClientData.EXIT_DESTINATIONS_SEARCH = text);

		this.fareZone = data.getZone1();
	}

	@Override
	protected void init2() {
		final boolean styled = AureliaUi.active();
		final int inset = styled ? Math.max(0, (width - 500) / 2) : 0;
		headerY = styled ? Math.max(0, (height - 316) / 2) : 0;
		bottom = height - headerY;
		paneWidth = width / 2 - inset;
		final int middle = width / 2;
		final int zone = styled ? middle + paneWidth / 2 : width / 4 * 3;
		setPositionsAndInit(inset, middle, zone);

		IDrawing.setPositionAndWidth(textFieldZone, zone + TEXT_FIELD_PADDING / 2, headerY + SQUARE_SIZE + TEXT_FIELD_PADDING / 2, paneWidth / 2 - TEXT_FIELD_PADDING);

		final int yExitText = bottom - SQUARE_SIZE * 2 - TEXT_FIELD_PADDING / 2;
		IDrawing.setPositionAndWidth(textFieldExitParentLetter, inset + TEXT_FIELD_PADDING / 2, yExitText, paneWidth / 2 - TEXT_FIELD_PADDING);
		IDrawing.setPositionAndWidth(textFieldExitParentNumber, inset + paneWidth / 2 + TEXT_FIELD_PADDING / 2, yExitText, paneWidth / 2 - TEXT_FIELD_PADDING);
		IDrawing.setPositionAndWidth(textFieldExitDestination, middle + TEXT_FIELD_PADDING / 2, yExitText, paneWidth - TEXT_FIELD_PADDING);

		IDrawing.setPositionAndWidth(buttonAddExitParent, inset, bottom - SQUARE_SIZE, paneWidth);
		IDrawing.setPositionAndWidth(buttonDoneExitParent, inset, bottom - SQUARE_SIZE, paneWidth);
		IDrawing.setPositionAndWidth(buttonAddExitDestination, middle, bottom - SQUARE_SIZE, paneWidth);
		IDrawing.setPositionAndWidth(buttonDoneExitDestination, middle, bottom - SQUARE_SIZE, paneWidth);

		textFieldZone.setText2(String.valueOf(fareZone));
		textFieldZone.setChangedListener2(fareZoneString -> {
			try {
				fareZone = Long.parseLong(fareZoneString);
			} catch (NumberFormatException e) {
				fareZone = 0;
			}
		});

		exitParentList.x = inset;
		exitParentList.y = headerY + EXIT_PANELS_START;
		exitParentList.height = bottom - headerY - EXIT_PANELS_START - SQUARE_SIZE;
		exitParentList.width = paneWidth;

		exitDestinationList.x = width / 2;
		exitDestinationList.y = headerY + EXIT_PANELS_START;
		exitDestinationList.height = bottom - headerY - EXIT_PANELS_START - SQUARE_SIZE;
		exitDestinationList.width = paneWidth;

		exitParentList.init(this::addChild);
		exitDestinationList.init(this::addChild);

		addChild(new ClickableWidget(textFieldZone));
		addChild(new ClickableWidget(textFieldExitParentLetter));
		addChild(new ClickableWidget(textFieldExitParentNumber));
		addChild(new ClickableWidget(textFieldExitDestination));
		addChild(new ClickableWidget(buttonAddExitParent));
		addChild(new ClickableWidget(buttonDoneExitParent));
		addChild(new ClickableWidget(buttonAddExitDestination));
		addChild(new ClickableWidget(buttonDoneExitDestination));

		changeEditingExit(null, -1);
	}

	@Override
	public void tick2() {
		super.tick2();

		if (clickDelay > 0) {
			clickDelay--;
		}

		textFieldZone.tick2();
		textFieldExitParentLetter.tick2();
		textFieldExitParentNumber.tick2();
		textFieldExitDestination.tick2();

		exitParentList.tick();
		exitDestinationList.tick();

		exitParentList.setData(getExitsForDashboardList(getStationExits(data, false)), false, false, true, false, false, true);
		final ObjectArrayList<DashboardListItem> exitDestinations = parentExists() ? editingExit.getDestinations().stream().map(value -> new DashboardListItem(0, value, 0)).collect(Collectors.toCollection(ObjectArrayList::new)) : new ObjectArrayList<>();
		exitDestinationList.setData(exitDestinations, false, false, true, true, false, true);
	}

	@Override
	public void render(GraphicsHolder graphicsHolder, int mouseX, int mouseY, float delta) {
		try {
			renderBackground(graphicsHolder);
			final boolean styled = AureliaUi.active();
			final int middle = width / 2;
			final int heading = exitParentList.y - SQUARE_SIZE;
			final int right = middle + paneWidth;
			final GuiDrawing guiDrawing = new GuiDrawing(graphicsHolder);
			guiDrawing.beginDrawingRectangle();
			if (styled) {
				guiDrawing.drawRectangle(exitParentList.x, headerY, right, bottom, AureliaPalette.FIELD);
				guiDrawing.drawRectangle(middle + paneWidth / 2, headerY, right, headerY + SQUARE_SIZE, AureliaPalette.RAISED);
				guiDrawing.drawRectangle(exitParentList.x, heading, right, heading + SQUARE_SIZE, AureliaPalette.RAISED);
			}
			guiDrawing.drawRectangle(middle, heading, middle + 1, bottom, styled ? AureliaPalette.LINE : ARGB_WHITE_TRANSLUCENT);
			guiDrawing.finishDrawingRectangle();
			renderTextFields(graphicsHolder);
			exitParentList.render(graphicsHolder);
			if (parentExists() || !styled) {
				exitDestinationList.render(graphicsHolder);
			}
			graphicsHolder.drawCenteredText(stationZoneText, styled ? right - paneWidth / 4 : width / 8 * 7, headerY + TEXT_PADDING, ARGB_WHITE);
			graphicsHolder.drawCenteredText(exitParentsText, exitParentList.x + paneWidth / 2, heading + TEXT_PADDING, ARGB_WHITE);
			if (parentExists() || styled) {
				graphicsHolder.drawCenteredText(exitDestinationsText, middle + paneWidth / 2, heading + TEXT_PADDING, parentExists() ? ARGB_WHITE : AureliaPalette.TEXT_DIM);
			}
			if (styled && !parentExists()) {
				final int hintY = (exitParentList.y + bottom) / 2;
				graphicsHolder.drawCenteredText(selectExit, middle + paneWidth / 2, hintY, AureliaPalette.TEXT_DIM);
				if (data.getExits().isEmpty()) {
					graphicsHolder.drawCenteredText(noExits, exitParentList.x + paneWidth / 2, hintY, AureliaPalette.TEXT_DIM);
				}
			}

			super.render(graphicsHolder, mouseX, mouseY, delta);
		} catch (Exception e) {
			Init.LOGGER.error("", e);
		}
	}

	@Override
	public void mouseMoved2(double mouseX, double mouseY) {
		exitParentList.mouseMoved(mouseX, mouseY);
		exitDestinationList.mouseMoved(mouseX, mouseY);
	}

	@Override
	public boolean mouseScrolled2(double mouseX, double mouseY, double amount) {
		exitParentList.mouseScrolled(mouseX, mouseY, amount);
		exitDestinationList.mouseScrolled(mouseX, mouseY, amount);
		return super.mouseScrolled2(mouseX, mouseY, amount);
	}

	@Override
	protected void saveData() {
		super.saveData();
		data.setZone1(fareZone);

		final ObjectArrayList<StationExit> exitsToRemove = new ObjectArrayList<>();
		final ObjectOpenHashSet<String> visitedExits = new ObjectOpenHashSet<>();
		data.getExits().forEach(exit -> {
			if (visitedExits.contains(exit.getName())) {
				exitsToRemove.add(exit);
			} else {
				visitedExits.add(exit.getName());
			}
		});
		exitsToRemove.forEach(data.getExits()::remove);

		InitClient.REGISTRY_CLIENT.sendPacketToServer(new PacketUpdateData(new UpdateDataRequest(MinecraftClientData.getDashboardInstance()).addStation(data)));
	}

	private void changeEditingExit(@Nullable StationExit editingExit, int editingDestinationIndex) {
		this.editingExit = editingExit;
		this.editingDestinationIndex = parentExists() ? editingDestinationIndex : -1;

		if (editingExit != null) {
			textFieldExitParentLetter.setText2(editingExit.getName().toUpperCase(Locale.ENGLISH).replaceAll("[^A-Z]", ""));
			textFieldExitParentNumber.setText2(editingExit.getName().replaceAll("\\D", ""));
		}
		if (editingExit != null && editingDestinationIndex >= 0 && editingDestinationIndex < editingExit.getDestinations().size()) {
			textFieldExitDestination.setText2(editingExit.getDestinations().get(editingDestinationIndex));
		} else {
			textFieldExitDestination.setText2("");
		}

		textFieldExitParentLetter.visible = editingExit != null;
		textFieldExitParentNumber.visible = editingExit != null;
		textFieldExitDestination.visible = editingDestinationIndex >= 0;
		buttonAddExitParent.visible = editingExit == null;
		buttonDoneExitParent.visible = editingExit != null;
		buttonAddExitDestination.visible = parentExists() && editingDestinationIndex < 0;
		buttonDoneExitDestination.visible = editingDestinationIndex >= 0;
		exitDestinationList.x = parentExists() ? width / 2 : width;
		exitDestinationList.setChromeHidden(AureliaUi.active() && !parentExists());
		exitParentList.height = bottom - headerY - EXIT_PANELS_START - (editingExit == null ? SQUARE_SIZE : SQUARE_SIZE * 2 + TEXT_FIELD_PADDING);
		exitDestinationList.height = bottom - headerY - EXIT_PANELS_START - (editingDestinationIndex >= 0 ? SQUARE_SIZE * 2 + TEXT_FIELD_PADDING : SQUARE_SIZE);
	}

	private void onDoneExitParent() {
		final String parentLetter = textFieldExitParentLetter.getText2();
		final String parentNumber = textFieldExitParentNumber.getText2();
		if (!parentLetter.isEmpty() && !parentNumber.isEmpty() && parentExists()) {
			try {
				final String exitName = parentLetter + Integer.parseInt(parentNumber);
				editingExit.setName(exitName);
				if (!data.getExits().contains(editingExit)) {
					final StationExit overlappingExit = getStationExit(exitName);
					if (overlappingExit == null) {
						data.getExits().add(editingExit);
					} else {
						overlappingExit.getDestinations().addAll(editingExit.getDestinations());
					}
				}
			} catch (Exception e) {
				Init.LOGGER.error("", e);
			}
		}
		changeEditingExit(null, -1);
	}

	private void onDoneExitDestination() {
		final String destination = textFieldExitDestination.getText2();
		if (parentExists() && editingDestinationIndex >= 0 && !destination.isEmpty()) {
			final ObjectArrayList<String> destinations = editingExit.getDestinations();
			if (editingDestinationIndex < destinations.size()) {
				destinations.set(editingDestinationIndex, destination);
			} else {
				destinations.add(destination);
			}
		}
		changeEditingExit(editingExit, -1);
	}

	private void onEditExitParent(DashboardListItem dashboardListItem, int index) {
		changeEditingExit(getStationExit(formatExitName(dashboardListItem.getName(true))), -1);
	}

	private void onDeleteExitParent(DashboardListItem dashboardListItem, int index) {
		data.getExits().remove(index);
		changeEditingExit(null, -1);
	}

	private void onEditExitDestination(DashboardListItem dashboardListItem, int index) {
		changeEditingExit(editingExit, index);
	}

	private void onSortExitDestination() {
		changeEditingExit(editingExit, -1);
	}

	private void onDeleteExitDestination(DashboardListItem dashboardListItem, int index) {
		if (parentExists()) {
			editingExit.getDestinations().remove(dashboardListItem.getName(true));
		}
		changeEditingExit(editingExit, -1);
	}

	private ObjectArrayList<String> getExitDestinationList() {
		return parentExists() ? editingExit.getDestinations() : new ObjectArrayList<>();
	}

	private void checkClickDelay(Runnable callback) {
		if (clickDelay == 0) {
			callback.run();
			clickDelay = 10;
		}
	}

	private boolean parentExists() {
		return editingExit != null;
	}

	@Nullable
	private StationExit getStationExit(String exitName) {
		for (final StationExit exit : data.getExits()) {
			if (exit.getName().equals(exitName)) {
				return exit;
			}
		}
		return null;
	}

	public static ObjectArrayList<StationExit> getStationExits(Station station, boolean addExitParents) {
		final ObjectArrayList<StationExit> newExits = new ObjectArrayList<>();
		final ObjectArrayList<StationExit> exits = station.getExits();
		final Object2ObjectOpenHashMap<String, StationExit> addedParentExits = new Object2ObjectOpenHashMap<>();
		Collections.sort(exits);
		exits.forEach(exit -> {
			if (addExitParents) {
				final String parentExitName = exit.getName().substring(0, 1);
				if (!addedParentExits.containsKey(parentExitName)) {
					final StationExit newExit = new StationExit();
					newExit.setName(parentExitName);
					newExits.add(newExit);
					addedParentExits.put(parentExitName, newExit);
				}
				final StationExit parentExit = addedParentExits.get(parentExitName);
				if (parentExit != null && parentExit != exit) {
					parentExit.getDestinations().addAll(exit.getDestinations());
				}
			}
			newExits.add(exit);
		});
		return newExits;
	}

	public static ObjectArrayList<DashboardListItem> getExitsForDashboardList(ObjectArrayList<StationExit> exits) {
		return exits.stream().map(stationExit -> {
			final ObjectArrayList<String> destinations = stationExit.getDestinations();
			final String additional = destinations.size() > 1 ? String.format("|(+%s)", destinations.size() - 1) : "";
			return new DashboardListItem(serializeExit(stationExit.getName()), String.format("%s%s", stationExit.getName(), destinations.isEmpty() ? "" : String.format("|%s%s", destinations.get(0), additional)), 0);
		}).collect(Collectors.toCollection(ObjectArrayList::new));
	}

	public static String deserializeExit(long code) {
		final StringBuilder exit = new StringBuilder();
		long charCodes = code;
		while (charCodes > 0) {
			exit.insert(0, (char) (charCodes & 0xFF));
			charCodes = charCodes >> 8;
		}
		return exit.toString();
	}

	private static long serializeExit(String exitName) {
		final char[] characters = exitName.toCharArray();
		long code = 0;
		for (final char character : characters) {
			code = code << 8;
			code += character;
		}
		return code;
	}

	private static String formatExitName(String text) {
		return text.split("\\|")[0];
	}
}

/*
 * Copyright (c) 2023, RTE (http://www.rte-france.com)
 *  This Source Code Form is subject to the terms of the Mozilla Public
 *  License, v. 2.0. If a copy of the MPL was not distributed with this
 *  file, You can obtain one at http://mozilla.org/MPL/2.0/.
 */
package com.farao_community.farao.gridcapa_core_cc.app.preprocessing;

import com.farao_community.farao.gridcapa_core_cc.app.inputs.rao_request.Header;
import com.farao_community.farao.gridcapa_core_cc.app.inputs.rao_request.Property;
import com.farao_community.farao.gridcapa_core_cc.app.inputs.rao_request.RequestMessage;
import com.farao_community.farao.gridcapa_core_cc.app.util.JaxbUtil;
import com.powsybl.commons.report.ReportNode;
import com.powsybl.iidm.network.Country;
import com.powsybl.openrao.raoapi.ZoneToZonePtdfDefinition;
import com.powsybl.openrao.raoapi.parameters.LoopFlowParameters;
import com.powsybl.openrao.raoapi.parameters.RaoParameters;
import com.powsybl.openrao.raoapi.parameters.RelativeMarginsParameters;
import com.powsybl.openrao.raoapi.parameters.extensions.OpenRaoSearchTreeParameters;
import com.powsybl.openrao.raoapi.parameters.extensions.SearchTreeRaoLoopFlowParameters;
import com.powsybl.openrao.raoapi.parameters.extensions.SearchTreeRaoRelativeMarginsParameters;
import com.powsybl.openrao.virtualhubs.BorderDirection;
import com.powsybl.openrao.virtualhubs.ControlArea;
import com.powsybl.openrao.virtualhubs.MarketArea;
import com.powsybl.openrao.virtualhubs.SynchronousArea;
import com.powsybl.openrao.virtualhubs.VirtualHub;
import com.powsybl.openrao.virtualhubs.VirtualHubsConfiguration;
import com.powsybl.openrao.virtualhubs.Voltage;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;

import java.math.BigDecimal;
import java.nio.file.Path;
import java.nio.file.Paths;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.Objects;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNotNull;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

/**
 * @author Mohamed BenRejeb {@literal <mohamed.ben-rejeb at rte-france.com>}
 * @author Thomas Bouquet {@literal <thomas.bouquet at rte-france.com>}
 * @author Vincent Bochet {@literal <vincent.bochet at rte-france.com>}
 */
@SpringBootTest
class RaoParametersServiceTest {

    private static final String FR = "FR";
    private static final String BE = "BE";
    private static final String ES = "ES";
    private static final String SK = "SK";
    private static final String EIC_FR = "10YFR-RTE------C";
    private static final String EIC_BE = "10YBE----------2";
    private static final String EIC_ES = "10YES-REE------0";
    private static final String EIC_SK = "10YSK-SEPS-----K";
    private static final String NODE_NAME_FR = "nodeNameFr";
    private static final String NODE_NAME_SK = "nodeNameSk";
    private static final boolean IS_AHC = false;
    private static final boolean IS_TECH_COUNTERPARTY = true;
    private static final boolean IS_LIVE = true;
    private static final boolean IS_MAIN_AREA = true;
    private static final boolean IS_S_DAC = true;
    private static final boolean IS_ITCP = true;
    private static final boolean IS_IGNORE_E_CS = true;
    private static final BigDecimal SPLITTING_FACTOR = BigDecimal.valueOf(2.1);
    private static final BigDecimal LF = BigDecimal.valueOf(1.5);
    private static final BigDecimal RLF = BigDecimal.valueOf(1.8);

    @Autowired
    private RaoParametersService raoParametersService;

    @Test
    void checkRaoParametersFilledCorrectly() {
        final Path pathRaoRequest = Paths.get(Objects.requireNonNull(getClass().getResource("/RaoIntegrationRequest.xml")).getPath());
        final RequestMessage raoRequestMessage = JaxbUtil.unmarshalFile(RequestMessage.class, pathRaoRequest);
        assertEquals("2020-03-29T23:00:00Z/2020-03-30T00:00:00Z", raoRequestMessage.getPayload().getRequestItems().getTimeInterval());
        final RaoParameters raoParameters = raoParametersService.createRaoParametersFromRequest(raoRequestMessage, buildVirtualHubsConfiguration());

        assertEquals(10.0, raoParameters.getRangeActionsOptimizationParameters().getPstRAMinImpactThreshold());

        final List<String> expectedLoopFlowConstraintCountries = Arrays.asList("CZ", "SK", "FR", "PL", "RO", "DE", "SI", "NL", "HR", "HU", "AT");
        final LoopFlowParameters loopFlowParameters = raoParameters.getLoopFlowParameters().orElse(null);
        assertNotNull(loopFlowParameters);
        final List<String> actualLoopFlowConstraintCountries = loopFlowParameters.getCountries().stream().map(Country::toString).toList();
        assertTrue(expectedLoopFlowConstraintCountries.size() == actualLoopFlowConstraintCountries.size()
                && expectedLoopFlowConstraintCountries.containsAll(actualLoopFlowConstraintCountries)
                && actualLoopFlowConstraintCountries.containsAll(expectedLoopFlowConstraintCountries));

        assertEquals(10.0, raoParameters.getTopoOptimizationParameters().getAbsoluteMinImpactThreshold());
    }

    private VirtualHubsConfiguration buildVirtualHubsConfiguration() {
        return new VirtualHubsConfiguration();
    }

    @Test
    void pstPenaltyCostTest() {
        final RequestMessage requestMessage = createRequestMessage("PST_RA_MIN_IMPACT", "42.0");
        final RaoParameters raoParameters = new RaoParameters(ReportNode.NO_OP);

        RaoParametersService.setPstPenaltyCost(requestMessage, raoParameters);

        assertNotNull(raoParameters.getRangeActionsOptimizationParameters());
        assertEquals(42.0, raoParameters.getRangeActionsOptimizationParameters().getPstRAMinImpactThreshold());
    }

    @Test
    void pstPenaltyCostNoValueTest() {
        final RequestMessage requestMessage = new RequestMessage();
        final Header header = new Header();
        requestMessage.setHeader(header);
        final RaoParameters raoParameters = new RaoParameters(ReportNode.NO_OP);

        RaoParametersService.setPstPenaltyCost(requestMessage, raoParameters);

        assertNotNull(raoParameters.getRangeActionsOptimizationParameters());
        assertEquals(0.0, raoParameters.getRangeActionsOptimizationParameters().getPstRAMinImpactThreshold());
    }

    @Test
    void absoluteMinimumImpactThresholdTest() {
        final RequestMessage requestMessage = createRequestMessage("TOPO_RA_MIN_IMPACT", "42.0");
        final RaoParameters raoParameters = new RaoParameters(ReportNode.NO_OP);

        RaoParametersService.setAbsoluteMinimumImpactThreshold(requestMessage, raoParameters);

        assertNotNull(raoParameters.getTopoOptimizationParameters());
        assertEquals(42.0, raoParameters.getTopoOptimizationParameters().getAbsoluteMinImpactThreshold());
    }

    @Test
    void absoluteMinimumImpactThresholdNoValueTest() {
        final RequestMessage requestMessage = new RequestMessage();
        final Header header = new Header();
        requestMessage.setHeader(header);
        final RaoParameters raoParameters = new RaoParameters(ReportNode.NO_OP);

        RaoParametersService.setAbsoluteMinimumImpactThreshold(requestMessage, raoParameters);

        assertNotNull(raoParameters.getTopoOptimizationParameters());
        assertEquals(0.0, raoParameters.getTopoOptimizationParameters().getAbsoluteMinImpactThreshold());
    }

    @Test
    void loopFlowCountriesWithExtensionTest() {
        final RequestMessage requestMessage = createRequestMessage("LF_CONSTRAINT_FR", "true");
        final RaoParameters raoParameters = new RaoParameters(ReportNode.NO_OP);

        final OpenRaoSearchTreeParameters openRaoSearchTreeParameters = new OpenRaoSearchTreeParameters(ReportNode.NO_OP);
        raoParameters.addExtension(OpenRaoSearchTreeParameters.class, openRaoSearchTreeParameters);
        final SearchTreeRaoLoopFlowParameters loopFlowParametersExtension = new SearchTreeRaoLoopFlowParameters();
        loopFlowParametersExtension.setConstraintAdjustmentCoefficient(35.0);
        openRaoSearchTreeParameters.setLoopFlowParameters(loopFlowParametersExtension);

        RaoParametersService.setLoopFlowCountries(requestMessage, raoParameters);

        final OpenRaoSearchTreeParameters retrievedExtension = raoParameters.getExtension(OpenRaoSearchTreeParameters.class);
        assertEquals(35.0, retrievedExtension.getLoopFlowParameters().get().getConstraintAdjustmentCoefficient());
        final LoopFlowParameters retrievedLoopFlowParameters = raoParameters.getLoopFlowParameters().get();
        assertNotNull(retrievedLoopFlowParameters.getCountries());
        assertTrue(retrievedLoopFlowParameters.getCountries().contains(Country.FR));
    }

    @Test
    void loopFlowCountriesWithoutExtensionTest() {
        final RequestMessage requestMessage = createRequestMessage("LF_CONSTRAINT_FR", "true");
        final RaoParameters raoParameters = new RaoParameters(ReportNode.NO_OP);
        final OpenRaoSearchTreeParameters openRaoSearchTreeParameters = new OpenRaoSearchTreeParameters(ReportNode.NO_OP);
        raoParameters.addExtension(OpenRaoSearchTreeParameters.class, openRaoSearchTreeParameters);
        final SearchTreeRaoLoopFlowParameters loopFlowParametersExtension = new SearchTreeRaoLoopFlowParameters();
        openRaoSearchTreeParameters.setLoopFlowParameters(loopFlowParametersExtension);

        RaoParametersService.setLoopFlowCountries(requestMessage, raoParameters);

        final OpenRaoSearchTreeParameters retrievedExtension = raoParameters.getExtension(OpenRaoSearchTreeParameters.class);
        assertEquals(0.0, retrievedExtension.getLoopFlowParameters().get().getConstraintAdjustmentCoefficient());
        final LoopFlowParameters retrievedLoopFlowParameters = raoParameters.getLoopFlowParameters().get();
        assertFalse(retrievedLoopFlowParameters.getCountries().isEmpty());
        assertTrue(retrievedLoopFlowParameters.getCountries().contains(Country.FR));
    }

    @Test
    void loopFlowCountriesGermanyTest() {
        final RequestMessage requestMessage = new RequestMessage();
        final Header header = new Header();
        requestMessage.setHeader(header);
        final Property propertyD2 = new Property();
        final Property propertyD4 = new Property();
        final Property propertyD7 = new Property();
        final Property propertyD8 = new Property();
        propertyD2.setName("LF_CONSTRAINT_D2");
        propertyD4.setName("LF_CONSTRAINT_D4");
        propertyD7.setName("LF_CONSTRAINT_D7");
        propertyD8.setName("LF_CONSTRAINT_D8");
        propertyD2.setValue("true");
        propertyD4.setValue("true");
        propertyD7.setValue("true");
        propertyD8.setValue("true");
        header.getProperty().add(propertyD2);
        header.getProperty().add(propertyD4);
        header.getProperty().add(propertyD7);
        header.getProperty().add(propertyD8);
        RaoParameters raoParameters = new RaoParameters(ReportNode.NO_OP);

        RaoParametersService.setLoopFlowCountries(requestMessage, raoParameters);

        final LoopFlowParameters retrievedLoopFlowParameters = raoParameters.getLoopFlowParameters().get();
        assertEquals(1, retrievedLoopFlowParameters.getCountries().size());
        assertTrue(retrievedLoopFlowParameters.getCountries().contains(Country.DE));
    }

    @Test
    void loopFlowCountriesWithBadCountryTest() {
        final RequestMessage requestMessage = createRequestMessage("LF_CONSTRAINT_test", "true");
        RaoParameters raoParameters = new RaoParameters(ReportNode.NO_OP);

        assertThrows(
                IllegalArgumentException.class,
                () -> RaoParametersService.setLoopFlowCountries(requestMessage, raoParameters)
        );
    }

    @Test
    void loopFlowCountriesFalseTest() {
        final RequestMessage requestMessage = createRequestMessage("LF_CONSTRAINT_FR", "false");
        final RaoParameters raoParameters = new RaoParameters(ReportNode.NO_OP);

        RaoParametersService.setLoopFlowCountries(requestMessage, raoParameters);

        final LoopFlowParameters retrievedLoopFlowParameters = raoParameters.getLoopFlowParameters().get();
        assertTrue(retrievedLoopFlowParameters.getCountries().isEmpty());
    }

    @Test
    void ptdfBoundariesWithExtensionTest() {
        final VirtualHubsConfiguration virtualHubsConfiguration = new VirtualHubsConfiguration();
        final RaoParameters raoParameters = new RaoParameters(ReportNode.NO_OP);
        final OpenRaoSearchTreeParameters openRaoSearchTreeParameters = new OpenRaoSearchTreeParameters(ReportNode.NO_OP);
        raoParameters.addExtension(OpenRaoSearchTreeParameters.class, openRaoSearchTreeParameters);
        final SearchTreeRaoRelativeMarginsParameters relativeMarginsParametersExtension = new SearchTreeRaoRelativeMarginsParameters();
        relativeMarginsParametersExtension.setPtdfSumLowerBound(76.0);
        openRaoSearchTreeParameters.setRelativeMarginsParameters(relativeMarginsParametersExtension);

        RaoParametersService.setPtdfBoundaries(virtualHubsConfiguration, raoParameters);

        assertEquals(76.0, raoParameters.getExtension(OpenRaoSearchTreeParameters.class).getRelativeMarginsParameters().get().getPtdfSumLowerBound());
    }

    @Test
    void ptdfBoundariesWithoutExtensionTest() {
        final VirtualHubsConfiguration virtualHubsConfiguration = new VirtualHubsConfiguration();
        final RaoParameters raoParameters = new RaoParameters(ReportNode.NO_OP);
        final OpenRaoSearchTreeParameters openRaoSearchTreeParameters = new OpenRaoSearchTreeParameters(ReportNode.NO_OP);
        raoParameters.addExtension(OpenRaoSearchTreeParameters.class, openRaoSearchTreeParameters);
        final SearchTreeRaoRelativeMarginsParameters relativeMarginsParametersExtension = new SearchTreeRaoRelativeMarginsParameters();
        openRaoSearchTreeParameters.setRelativeMarginsParameters(relativeMarginsParametersExtension);

        RaoParametersService.setPtdfBoundaries(virtualHubsConfiguration, raoParameters);

        assertTrue(raoParameters.getExtension(OpenRaoSearchTreeParameters.class).getRelativeMarginsParameters().get().getPtdfSumLowerBound() < 1.0);
    }

    @Test
    void ptdfBoundariesFromBorderDirectionsTest() {
        final VirtualHubsConfiguration virtualHubsConfiguration = new VirtualHubsConfiguration();

        final MarketArea marketAreaFr = createMarketArea(FR, EIC_FR, true, IS_AHC);
        final MarketArea marketAreaBe = createMarketArea(BE, EIC_BE, true, IS_AHC);
        final MarketArea marketAreaEs = createMarketArea(ES, EIC_ES, false, IS_AHC);
        final MarketArea marketAreaSk = createMarketArea(SK, EIC_SK, true, IS_AHC);
        virtualHubsConfiguration.addMarketArea(marketAreaFr);
        virtualHubsConfiguration.addMarketArea(marketAreaBe);
        virtualHubsConfiguration.addMarketArea(marketAreaEs);
        virtualHubsConfiguration.addMarketArea(marketAreaSk);

        virtualHubAddBorderDirection(virtualHubsConfiguration, FR, ES);
        virtualHubAddBorderDirection(virtualHubsConfiguration, FR, SK);
        virtualHubAddBorderDirection(virtualHubsConfiguration, BE, SK);
        virtualHubAddBorderDirection(virtualHubsConfiguration, SK, BE);

        final RaoParameters raoParameters = new RaoParameters(ReportNode.NO_OP);

        RaoParametersService.setPtdfBoundaries(virtualHubsConfiguration, raoParameters);

        RelativeMarginsParameters relativeMarginsParameters = raoParameters.getRelativeMarginsParameters().get();
        assertNotNull(relativeMarginsParameters.getPtdfBoundaries());
        assertEquals(2, relativeMarginsParameters.getPtdfBoundaries().size());
        List<String> ptdfBoundariesStrings = relativeMarginsParameters.getPtdfBoundaries().stream().map(ZoneToZonePtdfDefinition::toString).toList();
        assertTrue(ptdfBoundariesStrings.contains("{10YFR-RTE------C}-{10YSK-SEPS-----K}"));
        assertTrue(ptdfBoundariesStrings.contains("{10YBE----------2}-{10YSK-SEPS-----K}"));
    }

    @Test
    void ptdfBoundariesFromVirtualHubsTest() {
        final VirtualHubsConfiguration virtualHubsConfiguration = new VirtualHubsConfiguration();

        final MarketArea marketAreaFr = createMarketArea(FR, EIC_FR, true, IS_AHC);
        final MarketArea marketAreaBe = createMarketArea(BE, EIC_BE, true, IS_AHC);
        final MarketArea marketAreaEs = createMarketArea(ES, EIC_ES, false, IS_AHC);
        final MarketArea marketAreaSk = createMarketArea(SK, EIC_SK, true, IS_AHC);
        virtualHubsConfiguration.addMarketArea(marketAreaFr);
        virtualHubsConfiguration.addMarketArea(marketAreaBe);
        virtualHubsConfiguration.addMarketArea(marketAreaEs);
        virtualHubsConfiguration.addMarketArea(marketAreaSk);

        final VirtualHub virtualHubFr = createVirtualHub("FR1", "FR1-XXXXXXXXXXXX", true, NODE_NAME_FR, marketAreaFr, "BE1");
        final VirtualHub virtualHubBe1 = createVirtualHub("BE1", "BE1-XXXXXXXXXXXX", true, NODE_NAME_SK, marketAreaBe, "FR1");
        final VirtualHub virtualHubBe2 = createVirtualHub("BE2", "BE2-XXXXXXXXXXXX", true, NODE_NAME_SK, marketAreaBe, null);
        final VirtualHub virtualHubEs1 = createVirtualHub("ES1", "ES1-XXXXXXXXXXXX", true, NODE_NAME_SK, marketAreaEs, null);
        final VirtualHub virtualHubSk1 = createVirtualHub("SK1", "SK1-XXXXXXXXXXXX", false, NODE_NAME_SK, marketAreaSk, null);
        virtualHubsConfiguration.addVirtualHub(virtualHubFr);
        virtualHubsConfiguration.addVirtualHub(virtualHubBe1);
        virtualHubsConfiguration.addVirtualHub(virtualHubBe2);
        virtualHubsConfiguration.addVirtualHub(virtualHubEs1);
        virtualHubsConfiguration.addVirtualHub(virtualHubSk1);

        final RaoParameters raoParameters = new RaoParameters(ReportNode.NO_OP);
        RaoParametersService.setPtdfBoundaries(virtualHubsConfiguration, raoParameters);
        RelativeMarginsParameters relativeMarginsParameters = raoParameters.getRelativeMarginsParameters().get();

        assertNotNull(relativeMarginsParameters.getPtdfBoundaries());
        assertEquals(3, relativeMarginsParameters.getPtdfBoundaries().size());
        List<String> ptdfBoundariesStrings = relativeMarginsParameters.getPtdfBoundaries().stream().map(ZoneToZonePtdfDefinition::toString).toList();
        assertTrue(ptdfBoundariesStrings.contains("{10YBE----------2}-{BE2-XXXXXXXXXXXX}"));
        assertTrue(ptdfBoundariesStrings.contains("{10YES-REE------0}-{ES1-XXXXXXXXXXXX}"));
        assertTrue(ptdfBoundariesStrings.contains("{10YFR-RTE------C}-{FR1-XXXXXXXXXXXX}-{10YBE----------2}+{BE1-XXXXXXXXXXXX}"));
    }

    @Test
    void ptdfBoundariesConcatTest() {
        final VirtualHubsConfiguration virtualHubsConfiguration = new VirtualHubsConfiguration();

        final MarketArea marketAreaFr = createMarketArea(FR, EIC_FR, true, IS_AHC);
        final MarketArea marketAreaBe = createMarketArea(BE, EIC_BE, false, true);
        final MarketArea marketAreaSk = createMarketArea(SK, EIC_SK, true, IS_AHC);
        virtualHubsConfiguration.addMarketArea(marketAreaFr);
        virtualHubsConfiguration.addMarketArea(marketAreaBe);
        virtualHubsConfiguration.addMarketArea(marketAreaSk);

        virtualHubAddBorderDirection(virtualHubsConfiguration, FR, SK);

        final VirtualHub virtualHubFr = createVirtualHub("FR1", "FR1-XXXXXXXXXXXX", true, NODE_NAME_FR, marketAreaFr, "BE1");
        final VirtualHub virtualHubBe1 = createVirtualHub("BE1", "BE1-XXXXXXXXXXXX", true, NODE_NAME_SK, marketAreaBe, "FR1");
        virtualHubsConfiguration.addVirtualHub(virtualHubFr);
        virtualHubsConfiguration.addVirtualHub(virtualHubBe1);

        final RaoParameters raoParameters = new RaoParameters(ReportNode.NO_OP);
        RaoParametersService.setPtdfBoundaries(virtualHubsConfiguration, raoParameters);
        RelativeMarginsParameters relativeMarginsParameters = raoParameters.getRelativeMarginsParameters().get();

        assertNotNull(relativeMarginsParameters.getPtdfBoundaries());
        assertEquals(2, relativeMarginsParameters.getPtdfBoundaries().size());
        final List<String> ptdfBoundariesStrings = relativeMarginsParameters.getPtdfBoundaries().stream().map(ZoneToZonePtdfDefinition::toString).toList();
        assertTrue(ptdfBoundariesStrings.contains("{10YFR-RTE------C}-{10YSK-SEPS-----K}"));
        assertTrue(ptdfBoundariesStrings.contains("{10YFR-RTE------C}-{FR1-XXXXXXXXXXXX}-{10YBE----------2}+{BE1-XXXXXXXXXXXX}"));
    }

    @Test
    void testEiCode() {
        final VirtualHubsConfiguration virtualHubsConfiguration = new VirtualHubsConfiguration();

        final MarketArea marketAreaDk = createMarketArea("DK1", "DK1-XXXXXXXXXXXX", true, true);
        final MarketArea marketAreaDe = createMarketArea("DE", "DE-XXXXXXXXXXXXX", true, IS_AHC);
        virtualHubsConfiguration.addMarketArea(marketAreaDk);
        virtualHubsConfiguration.addMarketArea(marketAreaDe);

        virtualHubAddBorderDirection(virtualHubsConfiguration, "DK1", "DE");

        final RaoParameters raoParameters = new RaoParameters(ReportNode.NO_OP);
        RaoParametersService.setPtdfBoundaries(virtualHubsConfiguration, raoParameters);
        final RelativeMarginsParameters relativeMarginsParameters = raoParameters.getRelativeMarginsParameters().get();

        assertNotNull(relativeMarginsParameters.getPtdfBoundaries());
        assertEquals(1, relativeMarginsParameters.getPtdfBoundaries().size());
        final List<String> ptdfBoundariesStrings = relativeMarginsParameters.getPtdfBoundaries().stream().map(ZoneToZonePtdfDefinition::toString).toList();
        assertTrue(ptdfBoundariesStrings.contains("{DE-XXXXXXXXXXXXX}-{DK1-XXXXXXXXXXXX}"));
    }

    private RequestMessage createRequestMessage(String propertyName, String propertyValue) {
        final RequestMessage requestMessage = new RequestMessage();
        final Header header = new Header();
        requestMessage.setHeader(header);
        final Property property = new Property();
        header.getProperty().add(property);
        property.setName(propertyName);
        property.setValue(propertyValue);
        return requestMessage;
    }

    private VirtualHub createVirtualHub(final String code, final String eic, final boolean isMcParticipant,
                                        final String nodeName, final MarketArea relatedMa, final String oppositeHub) {
        return new VirtualHub(code, eic, isMcParticipant, IS_AHC, nodeName, relatedMa, oppositeHub, IS_S_DAC, SPLITTING_FACTOR, LF, RLF);
    }

    private MarketArea createMarketArea(final String code, final String eic, final boolean isMcParticipant, final boolean isAhc) {
        final Map<String, String> localLOT3Parameters = new HashMap<>();
        final List<Voltage> initialVoltages = new ArrayList<>();
        final SynchronousArea synchronousArea = new SynchronousArea(code, eic, IS_LIVE, IS_MAIN_AREA, localLOT3Parameters, initialVoltages);
        final ControlArea relatedCa = new ControlArea(code, eic, isMcParticipant, IS_TECH_COUNTERPARTY, IS_S_DAC);
        return new MarketArea(code, eic, isMcParticipant, isAhc, IS_TECH_COUNTERPARTY, IS_S_DAC, synchronousArea, relatedCa, IS_ITCP, IS_IGNORE_E_CS);
    }

    private void virtualHubAddBorderDirection(final VirtualHubsConfiguration virtualHubsConfiguration,
                                              final String fromCountry, final String toCountry) {
        virtualHubsConfiguration.addBorderDirection(new BorderDirection(fromCountry, toCountry, IS_AHC, IS_S_DAC));
    }
}

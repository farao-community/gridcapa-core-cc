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
import com.powsybl.openrao.virtualhubs.MarketArea;
import com.powsybl.openrao.virtualhubs.VirtualHub;
import com.powsybl.openrao.virtualhubs.VirtualHubsConfiguration;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;

import java.nio.file.Paths;
import java.util.Arrays;
import java.util.List;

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
    private static final boolean IS_S_DAC = true;
    private static final boolean IS_ITCP = true;
    private static final boolean IS_IGNORE_E_CS = true;

    @Autowired
    private RaoParametersService raoParametersService;

    @Test
    void checkRaoParametersFilledCorrectly() {
        final RequestMessage raoRequestMessage = JaxbUtil.unmarshalFile(RequestMessage.class, Paths.get(getClass().getResource("/RaoIntegrationRequest.xml").getPath()));
        assertEquals("2020-03-29T23:00:00Z/2020-03-30T00:00:00Z", raoRequestMessage.getPayload().getRequestItems().getTimeInterval());
        final RaoParameters raoParameters = raoParametersService.createRaoParametersFromRequest(raoRequestMessage, buildVirtualHubsConfiguration());

        assertEquals(10.0, raoParameters.getRangeActionsOptimizationParameters().getPstRAMinImpactThreshold());

        final List<String> expectedLoopFlowConstraintCountries = Arrays.asList("CZ", "SK", "FR", "PL", "RO", "DE", "SI", "NL", "HR", "HU", "AT");
        final List<String> actualLoopFlowConstraintCountries = raoParameters.getLoopFlowParameters().get().getCountries().stream().map(Country::toString).toList();

        assertTrue(expectedLoopFlowConstraintCountries.containsAll(actualLoopFlowConstraintCountries)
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
        addRequestHeaderProperty(header, "LF_CONSTRAINT_D2", "true");
        addRequestHeaderProperty(header, "LF_CONSTRAINT_D4", "true");
        addRequestHeaderProperty(header, "LF_CONSTRAINT_D7", "true");
        addRequestHeaderProperty(header, "LF_CONSTRAINT_D8", "true");
        RaoParameters raoParameters = new RaoParameters(ReportNode.NO_OP);

        RaoParametersService.setLoopFlowCountries(requestMessage, raoParameters);

        final LoopFlowParameters retrievedLoopFlowParameters = raoParameters.getLoopFlowParameters().get();
        assertEquals(1, retrievedLoopFlowParameters.getCountries().size());
        assertTrue(retrievedLoopFlowParameters.getCountries().contains(Country.DE));
    }

    @Test
    void loopFlowCountriesSemTest() {
        final RequestMessage requestMessage = createRequestMessage("LF_Constraint_SEM", "true");
        final RaoParameters raoParameters = new RaoParameters(ReportNode.NO_OP);

        RaoParametersService.setLoopFlowCountries(requestMessage, raoParameters);

        final LoopFlowParameters retrievedLoopFlowParameters = raoParameters.getLoopFlowParameters().get();
        assertEquals(1, retrievedLoopFlowParameters.getCountries().size());
        assertTrue(retrievedLoopFlowParameters.getCountries().contains(Country.IE));
    }

    @Test
    void loopFlowCountriesWithBadCountryTest() {
        final RequestMessage requestMessage = createRequestMessage("LF_CONSTRAINT_test", "true");
        final RaoParameters raoParameters = new RaoParameters(ReportNode.NO_OP);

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
        virtualHubsConfiguration.addMarketArea(createMarketArea(FR, EIC_FR, true, false));
        virtualHubsConfiguration.addMarketArea(createMarketArea(BE, EIC_BE, true, false));
        virtualHubsConfiguration.addMarketArea(createMarketArea(ES, EIC_ES, false, false));
        virtualHubsConfiguration.addMarketArea(createMarketArea(SK, EIC_SK, true, false));
        virtualHubsConfiguration.addBorderDirection(createBorderDirection(FR, ES));
        virtualHubsConfiguration.addBorderDirection(createBorderDirection(FR, SK));
        virtualHubsConfiguration.addBorderDirection(createBorderDirection(BE, SK));
        virtualHubsConfiguration.addBorderDirection(createBorderDirection(SK, BE));
        final RaoParameters raoParameters = new RaoParameters(ReportNode.NO_OP);

        RaoParametersService.setPtdfBoundaries(virtualHubsConfiguration, raoParameters);

        final RelativeMarginsParameters relativeMarginsParameters = raoParameters.getRelativeMarginsParameters().get();
        assertNotNull(relativeMarginsParameters.getPtdfBoundaries());
        assertEquals(2, relativeMarginsParameters.getPtdfBoundaries().size());
        final List<String> ptdfBoundariesStrings = relativeMarginsParameters.getPtdfBoundaries().stream().map(ZoneToZonePtdfDefinition::toString).toList();
        assertTrue(ptdfBoundariesStrings.contains("{10YFR-RTE------C}-{10YSK-SEPS-----K}"));
        assertTrue(ptdfBoundariesStrings.contains("{10YBE----------2}-{10YSK-SEPS-----K}"));
    }

    @Test
    void ptdfBoundariesFromVirtualHubsTest() {
        final VirtualHubsConfiguration virtualHubsConfiguration = new VirtualHubsConfiguration();
        final MarketArea marketAreaFr = createMarketArea(FR, EIC_FR, true, false);
        final MarketArea marketAreaBe = createMarketArea(BE, EIC_BE, true, false);
        final MarketArea marketAreaEs = createMarketArea(ES, EIC_ES, false, false);
        final MarketArea marketAreaSk = createMarketArea(SK, EIC_SK, true, false);
        virtualHubsConfiguration.addMarketArea(marketAreaFr);
        virtualHubsConfiguration.addMarketArea(marketAreaBe);
        virtualHubsConfiguration.addMarketArea(marketAreaEs);
        virtualHubsConfiguration.addMarketArea(marketAreaSk);
        virtualHubsConfiguration.addVirtualHub(createVirtualHub("FR1", "FR1-XXXXXXXXXXXX", true, NODE_NAME_FR, marketAreaFr, "BE1"));
        virtualHubsConfiguration.addVirtualHub(createVirtualHub("BE1", "BE1-XXXXXXXXXXXX", true, NODE_NAME_SK, marketAreaBe, "FR1"));
        virtualHubsConfiguration.addVirtualHub(createVirtualHub("BE2", "BE2-XXXXXXXXXXXX", true, NODE_NAME_SK, marketAreaBe, null));
        virtualHubsConfiguration.addVirtualHub(createVirtualHub("ES1", "ES1-XXXXXXXXXXXX", true, NODE_NAME_SK, marketAreaEs, null));
        virtualHubsConfiguration.addVirtualHub(createVirtualHub("SK1", "SK1-XXXXXXXXXXXX", false, NODE_NAME_SK, marketAreaSk, null));

        final VirtualHub virtualHubFr = createVirtualHub("FR1", "FR1-XXXXXXXXXXXX", true, NODE_NAME_FR, marketAreaFr, "BE1");
        final VirtualHub virtualHubBe1 = createVirtualHub("BE1", "BE1-XXXXXXXXXXXX", true, NODE_NAME_SK, marketAreaBe, "FR1");
        final VirtualHub virtualHubBe2 = createVirtualHub("BE2", "BE2-XXXXXXXXXXXX", true, NODE_NAME_SK, marketAreaBe, null);
        final VirtualHub virtualHubEs = createVirtualHub("ES1", "ES1-XXXXXXXXXXXX", true, NODE_NAME_SK, marketAreaEs, null);
        final VirtualHub virtualHubSk = createVirtualHub("SK1", "SK1-XXXXXXXXXXXX", false, NODE_NAME_SK, marketAreaSk, null);
        virtualHubsConfiguration.addVirtualHub(virtualHubFr);
        virtualHubsConfiguration.addVirtualHub(virtualHubBe1);
        virtualHubsConfiguration.addVirtualHub(virtualHubBe2);
        virtualHubsConfiguration.addVirtualHub(virtualHubEs);
        virtualHubsConfiguration.addVirtualHub(virtualHubSk);

        final RaoParameters raoParameters = new RaoParameters(ReportNode.NO_OP);
        RaoParametersService.setPtdfBoundaries(virtualHubsConfiguration, raoParameters);
        final RelativeMarginsParameters relativeMarginsParameters = raoParameters.getRelativeMarginsParameters().get();

        assertNotNull(relativeMarginsParameters.getPtdfBoundaries());
        assertEquals(3, relativeMarginsParameters.getPtdfBoundaries().size());
        final List<String> ptdfBoundariesStrings = relativeMarginsParameters.getPtdfBoundaries().stream().map(ZoneToZonePtdfDefinition::toString).toList();
        assertTrue(ptdfBoundariesStrings.contains("{10YBE----------2}-{BE2-XXXXXXXXXXXX}"));
        assertTrue(ptdfBoundariesStrings.contains("{10YES-REE------0}-{ES1-XXXXXXXXXXXX}"));
        assertTrue(ptdfBoundariesStrings.contains("{10YFR-RTE------C}-{FR1-XXXXXXXXXXXX}-{10YBE----------2}+{BE1-XXXXXXXXXXXX}"));
    }

    @Test
    void ptdfBoundariesConcatTest() {
        final VirtualHubsConfiguration virtualHubsConfiguration = new VirtualHubsConfiguration();
        final MarketArea marketAreaFr = createMarketArea(FR, EIC_FR, true, false);
        final MarketArea marketAreaBe = createMarketArea(BE, EIC_BE, false, true);
        final MarketArea marketAreaSk = createMarketArea(SK, EIC_SK, true, false);
        virtualHubsConfiguration.addMarketArea(marketAreaFr);
        virtualHubsConfiguration.addMarketArea(marketAreaBe);
        virtualHubsConfiguration.addMarketArea(marketAreaSk);
        virtualHubsConfiguration.addBorderDirection(createBorderDirection(FR, SK));
        virtualHubsConfiguration.addVirtualHub(createVirtualHub("FR1", "FR1-XXXXXXXXXXXX", true, NODE_NAME_FR, marketAreaFr, "BE1"));
        virtualHubsConfiguration.addVirtualHub(createVirtualHub("BE1", "BE1-XXXXXXXXXXXX", false, NODE_NAME_SK, marketAreaBe, "FR1"));

        final VirtualHub virtualHubFr = createVirtualHub("FR1", "FR1-XXXXXXXXXXXX", true, NODE_NAME_FR, marketAreaFr, "BE1");
        final VirtualHub virtualHubBe = createVirtualHub("BE1", "BE1-XXXXXXXXXXXX", true, NODE_NAME_SK, marketAreaBe, "FR1");
        virtualHubsConfiguration.addVirtualHub(virtualHubFr);
        virtualHubsConfiguration.addVirtualHub(virtualHubBe);

        final RaoParameters raoParameters = new RaoParameters(ReportNode.NO_OP);
        RaoParametersService.setPtdfBoundaries(virtualHubsConfiguration, raoParameters);
        final RelativeMarginsParameters relativeMarginsParameters = raoParameters.getRelativeMarginsParameters().get();

        assertNotNull(relativeMarginsParameters.getPtdfBoundaries());
        assertEquals(2, relativeMarginsParameters.getPtdfBoundaries().size());
        final List<String> ptdfBoundariesStrings = relativeMarginsParameters.getPtdfBoundaries().stream().map(ZoneToZonePtdfDefinition::toString).toList();
        assertTrue(ptdfBoundariesStrings.contains("{10YFR-RTE------C}-{10YSK-SEPS-----K}"));
        assertTrue(ptdfBoundariesStrings.contains("{10YFR-RTE------C}-{FR1-XXXXXXXXXXXX}-{10YBE----------2}+{BE1-XXXXXXXXXXXX}"));
    }

    @Test
    void testEiCode() {
        final VirtualHubsConfiguration virtualHubsConfiguration = new VirtualHubsConfiguration();
        final MarketArea marketAreaDk = createMarketArea("DK1", "DK1-XXXXXXXXXXXX", false, true);
        final MarketArea marketAreaDe = createMarketArea("DE", "DE-XXXXXXXXXXXXX", true, false);
        virtualHubsConfiguration.addMarketArea(marketAreaDk);
        virtualHubsConfiguration.addMarketArea(marketAreaDe);
        virtualHubsConfiguration.addBorderDirection(createBorderDirection("DK1", "DE"));

        final BorderDirection borderDirectionFrSk = createBorderDirection("DK1", "DE");
        virtualHubsConfiguration.addBorderDirection(borderDirectionFrSk);

        final RaoParameters raoParameters = new RaoParameters(ReportNode.NO_OP);
        RaoParametersService.setPtdfBoundaries(virtualHubsConfiguration, raoParameters);
        final RelativeMarginsParameters relativeMarginsParameters = raoParameters.getRelativeMarginsParameters().get();

        assertNotNull(relativeMarginsParameters.getPtdfBoundaries());
        assertEquals(1, relativeMarginsParameters.getPtdfBoundaries().size());
        final List<String> ptdfBoundariesStrings = relativeMarginsParameters.getPtdfBoundaries().stream().map(ZoneToZonePtdfDefinition::toString).toList();
        assertTrue(ptdfBoundariesStrings.contains("{DE-XXXXXXXXXXXXX}-{DK1-XXXXXXXXXXXX}"));
    }

    private RequestMessage createRequestMessage(final String propertyName, final String propertyValue) {
        final RequestMessage requestMessage = new RequestMessage();
        final Header header = new Header();
        requestMessage.setHeader(header);
        addRequestHeaderProperty(header, propertyName, propertyValue);
        return requestMessage;
    }

    private void addRequestHeaderProperty(final Header header, final String propertyName, final String propertyValue) {
        final Property property = new Property();
        property.setName(propertyName);
        property.setValue(propertyValue);
        header.getProperty().add(property);
    }

    private VirtualHub createVirtualHub(final String code, final String eic, final boolean isMcParticipant,
                                        final String nodeName, final MarketArea relatedMa, final String oppositeHub) {
        return new VirtualHub(code, eic, isMcParticipant, IS_AHC, nodeName, relatedMa, oppositeHub, IS_S_DAC, null, null, null);
    }

    private MarketArea createMarketArea(final String code, final String eic, final boolean isMcParticipant, final boolean isAhc) {
        return new MarketArea(code, eic, isMcParticipant, isAhc, IS_TECH_COUNTERPARTY, IS_S_DAC, null, null, IS_ITCP, IS_IGNORE_E_CS);
    }

    private BorderDirection createBorderDirection(final String fromCountry, final String toCountry) {
        return new BorderDirection(fromCountry, toCountry, IS_AHC, IS_S_DAC);
    }
}

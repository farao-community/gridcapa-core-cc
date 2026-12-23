/*
 * Copyright (c) 2023, RTE (http://www.rte-france.com)
 *  This Source Code Form is subject to the terms of the Mozilla Public
 *  License, v. 2.0. If a copy of the MPL was not distributed with this
 *  file, You can obtain one at http://mozilla.org/MPL/2.0/.
 */
package com.farao_community.farao.gridcapa_core_cc.common.services;

import com.farao_community.farao.gridcapa_core_cc.api.exception.CoreCCInternalException;
import com.powsybl.commons.datasource.MemDataSource;
import com.powsybl.computation.local.LocalComputationManager;
import com.powsybl.iidm.network.Identifiable;
import com.powsybl.iidm.network.ImportConfig;
import com.powsybl.iidm.network.Network;
import org.assertj.core.api.Assertions;
import org.assertj.core.api.SoftAssertions;
import org.junit.jupiter.api.Test;

import java.io.InputStream;
import java.nio.file.Path;
import java.nio.file.Paths;
import java.util.Properties;

/**
 * @author Baptiste Seguinot {@literal <baptiste.seguinot at rte-france.com}
 * @author Thomas Bouquet {@literal <thomas.bouquet at rte-france.com>}
 */

class ItalianBiddingZonesPostProcessorsRoundTripTest {
    private static final String NETWORK_FILE = "/network_with_IT_BZ.uct";
    private static final Properties NETWORK_IMPORT_PARAMETERS = new Properties();
    private static final Properties NETWORK_EXPORT_PARAMETERS = new Properties();

    static {
        NETWORK_IMPORT_PARAMETERS.setProperty("ucte.import.post-processors", ItalianBiddingZonesImportPostProcessor.SERVICE_NAME);
        NETWORK_EXPORT_PARAMETERS.setProperty("ucte.export.post-processors", ItalianBiddingZonesExportPostProcessor.SERVICE_NAME);
    }

    @Test
    void roundTripTestWithImportExportPostProcessing() {
        final Path pathToNetworkFile = Paths.get(getClass().getResource(NETWORK_FILE).getPath());
        final Network network = Network.read(pathToNetworkFile, LocalComputationManager.getDefault(), ImportConfig.CACHE.get(), NETWORK_IMPORT_PARAMETERS);
        Assertions.assertThat(network).isNotNull();
        assertNodesHaveBiddingZoneDataAsProperty(network);

        final MemDataSource memDataSource = new MemDataSource();
        network.write("UCTE", NETWORK_EXPORT_PARAMETERS, memDataSource);

        try (
            final InputStream is = memDataSource.newInputStream("", "uct");
        ) {
            final String exportedNetworkWithPostProcessor = new String(is.readAllBytes());
            Assertions.assertThat(exportedNetworkWithPostProcessor).isNotNull();
            // With post-processing, bidding-zone-related information should be added in the comments section
            // Bidding zones are sorted alphabetically
            Assertions.assertThat(exportedNetworkWithPostProcessor)
                .containsSubsequence(
                    "Bidding zones grouped in nodes of IT: BZ_D=1, BZ_C=5, BZ_B=3, BZ_A=4",
                    "BZ_A 4 Nodes First Node: ITA_1111, Last Node: ITA_1411",
                    "BZ_B 3 Nodes First Node: ITA_1121, Last Node: ITA_1321",
                    "BZ_C 5 Nodes First Node: ITA_1131, Last Node: ITA_1531",
                    "BZ_D 1 Nodes First Node: ITA_1141, Last Node: ITA_1141"
                );
            // With post-processing, nodes are sorted by bidding zone, then alphabetically
            // Bidding zones are themselves sorted alphabetically
            Assertions.assertThat(exportedNetworkWithPostProcessor)
                .containsSubsequence(
                    "ITA_1111", "ITA_1211", "ITA_1311", "ITA_1411",
                    "ITA_1121", "ITA_1221", "ITA_1321",
                    "ITA_1131", "ITA_1231", "ITA_1331", "ITA_1431", "ITA_1531",
                    "ITA_1141"
                );
        } catch (final Exception e) {
            throw new CoreCCInternalException("Network with PRA could not be uploaded to MinIO", e);
        }
    }

    @Test
    void roundTripTestWithImportPostProcessing() {
        final Path pathToNetworkFile = Paths.get(getClass().getResource(NETWORK_FILE).getPath());
        final Network network = Network.read(pathToNetworkFile, LocalComputationManager.getDefault(), ImportConfig.CACHE.get(), NETWORK_IMPORT_PARAMETERS);
        Assertions.assertThat(network).isNotNull();
        assertNodesHaveBiddingZoneDataAsProperty(network);

        final MemDataSource memDataSource = new MemDataSource();
        network.write("UCTE", new Properties(), memDataSource);

        try (
            final InputStream is = memDataSource.newInputStream("", "uct");
        ) {
            final String exportedNetworkWithPostProcessor = new String(is.readAllBytes());
            Assertions.assertThat(exportedNetworkWithPostProcessor).isNotNull();
            // If no post-processing, no bidding-zone-related information should be added in the comments section
            Assertions.assertThat(exportedNetworkWithPostProcessor)
                .doesNotContain(
                    "Bidding zones grouped in nodes of IT: BZ_D=1, BZ_C=5, BZ_B=3, BZ_A=4",
                    "BZ_A 4 Nodes First Node: ITA_1111, Last Node: ITA_1411",
                    "BZ_B 3 Nodes First Node: ITA_1121, Last Node: ITA_1321",
                    "BZ_C 5 Nodes First Node: ITA_1131, Last Node: ITA_1531",
                    "BZ_D 1 Nodes First Node: ITA_1141, Last Node: ITA_1141"
                );
            // If no post-processing, nodes are naturally sorted alphabetically
            Assertions.assertThat(exportedNetworkWithPostProcessor)
                .containsSubsequence(
                    "ITA_1111", "ITA_1121", "ITA_1131", "ITA_1141",
                    "ITA_1211", "ITA_1221", "ITA_1231",
                    "ITA_1311", "ITA_1321", "ITA_1331",
                    "ITA_1411", "ITA_1431",
                    "ITA_1531"
                );
        } catch (final Exception e) {
            throw new CoreCCInternalException("Network with PRA could not be uploaded to MinIO", e);
        }
    }

    @Test
    void roundTripTestWithExportPostProcessing() {
        final Path pathToNetworkFile = Paths.get(getClass().getResource(NETWORK_FILE).getPath());
        final Network network = Network.read(pathToNetworkFile, LocalComputationManager.getDefault(), ImportConfig.CACHE.get(), new Properties());
        Assertions.assertThat(network).isNotNull();
        SoftAssertions softly = new SoftAssertions();
        for (final Identifiable i : network.getIdentifiables()) {
            softly.assertThat(i.getProperty("internalBiddingZone")).isNull();
        }
        softly.assertAll();

        final MemDataSource memDataSource = new MemDataSource();
        network.write("UCTE", NETWORK_EXPORT_PARAMETERS, memDataSource);

        try (
            final InputStream is = memDataSource.newInputStream("", "uct");
        ) {
            final String exportedNetworkWithPostProcessor = new String(is.readAllBytes());
            Assertions.assertThat(exportedNetworkWithPostProcessor).isNotNull();
            // If no import post-processing, no bidding-zone-related information should be added in the comments section
            Assertions.assertThat(exportedNetworkWithPostProcessor)
                .doesNotContain(
                    "Bidding zones grouped in nodes of IT: BZ_D=1, BZ_C=5, BZ_B=3, BZ_A=4",
                    "BZ_A 4 Nodes First Node: ITA_1111, Last Node: ITA_1411",
                    "BZ_B 3 Nodes First Node: ITA_1121, Last Node: ITA_1321",
                    "BZ_C 5 Nodes First Node: ITA_1131, Last Node: ITA_1531",
                    "BZ_D 1 Nodes First Node: ITA_1141, Last Node: ITA_1141"
                );
            // If no post-processing, nodes are naturally sorted alphabetically
            Assertions.assertThat(exportedNetworkWithPostProcessor)
                .containsSubsequence(
                    "ITA_1111", "ITA_1121", "ITA_1131", "ITA_1141",
                    "ITA_1211", "ITA_1221", "ITA_1231",
                    "ITA_1311", "ITA_1321", "ITA_1331",
                    "ITA_1411", "ITA_1431",
                    "ITA_1531"
                );
        } catch (final Exception e) {
            throw new CoreCCInternalException("Network with PRA could not be uploaded to MinIO", e);
        }
    }

    private static void assertNodesHaveBiddingZoneDataAsProperty(final Network network) {
        SoftAssertions softly = new SoftAssertions();
        softly.assertThat(network.getIdentifiable("ITA_1111").getProperty("internalBiddingZone")).isEqualTo("BZ_A");
        softly.assertThat(network.getIdentifiable("ITA_1211").getProperty("internalBiddingZone")).isEqualTo("BZ_A");
        softly.assertThat(network.getIdentifiable("ITA_1311").getProperty("internalBiddingZone")).isEqualTo("BZ_A");
        softly.assertThat(network.getIdentifiable("ITA_1411").getProperty("internalBiddingZone")).isEqualTo("BZ_A");
        softly.assertThat(network.getIdentifiable("ITA_1121").getProperty("internalBiddingZone")).isEqualTo("BZ_B");
        softly.assertThat(network.getIdentifiable("ITA_1221").getProperty("internalBiddingZone")).isEqualTo("BZ_B");
        softly.assertThat(network.getIdentifiable("ITA_1321").getProperty("internalBiddingZone")).isEqualTo("BZ_B");
        softly.assertThat(network.getIdentifiable("ITA_1131").getProperty("internalBiddingZone")).isEqualTo("BZ_C");
        softly.assertThat(network.getIdentifiable("ITA_1231").getProperty("internalBiddingZone")).isEqualTo("BZ_C");
        softly.assertThat(network.getIdentifiable("ITA_1331").getProperty("internalBiddingZone")).isEqualTo("BZ_C");
        softly.assertThat(network.getIdentifiable("ITA_1431").getProperty("internalBiddingZone")).isEqualTo("BZ_C");
        softly.assertThat(network.getIdentifiable("ITA_1531").getProperty("internalBiddingZone")).isEqualTo("BZ_C");
        softly.assertThat(network.getIdentifiable("ITA_1141").getProperty("internalBiddingZone")).isEqualTo("BZ_D");
        softly.assertAll();
    }
}

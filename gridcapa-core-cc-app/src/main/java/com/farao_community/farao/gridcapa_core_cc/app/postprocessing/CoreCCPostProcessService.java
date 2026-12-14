/*
 * Copyright (c) 2026, RTE (http://www.rte-france.com)
 *  This Source Code Form is subject to the terms of the Mozilla Public
 *  License, v. 2.0. If a copy of the MPL was not distributed with this
 *  file, You can obtain one at http://mozilla.org/MPL/2.0/.
 */
package com.farao_community.farao.gridcapa_core_cc.app.postprocessing;

import com.farao_community.farao.gridcapa_core_cc.api.resource.CoreCCFileResource;
import com.farao_community.farao.gridcapa_core_cc.api.resource.HourlyRaoResult;
import com.farao_community.farao.gridcapa_core_cc.api.resource.HourlyRaoResultStatus;
import com.farao_community.farao.gridcapa_core_cc.api.resource.InternalCoreCCRequest;
import com.farao_community.farao.gridcapa_core_cc.app.entities.CgmsAndXmlHeader;
import com.farao_community.farao.gridcapa_core_cc.common.services.CoreUcteNetworkImporter;
import com.farao_community.farao.gridcapa_core_cc.app.services.FileExporter;
import com.farao_community.farao.gridcapa_core_cc.app.services.FileImporter;
import com.powsybl.commons.report.ReportNode;
import com.powsybl.glsk.commons.ZonalData;
import com.powsybl.iidm.network.Network;
import com.powsybl.openrao.data.crac.api.Crac;
import com.powsybl.openrao.data.crac.io.fbconstraint.FbConstraintCreationContext;
import com.powsybl.openrao.data.raoresult.api.RaoResult;
import com.powsybl.openrao.data.refprog.referenceprogram.ReferenceProgram;
import com.powsybl.openrao.raoapi.parameters.RaoParameters;
import com.powsybl.openrao.virtualhubs.VirtualHub;
import com.powsybl.openrao.virtualhubs.VirtualHubsConfiguration;
import com.powsybl.sensitivity.SensitivityVariableSet;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.stereotype.Service;

import java.nio.file.Path;
import java.time.Instant;
import java.util.List;

import static com.farao_community.farao.gridcapa_core_cc.api.resource.HourlyRaoResultErrorCode.TS_PREPROCESSING_FAILURE;

/**
 * @author Vincent Bochet {@literal <vincent.bochet at rte-france.com>}
 */
@Service
public class CoreCCPostProcessService {
    private static final Logger LOGGER = LoggerFactory.getLogger(CoreCCPostProcessService.class);

    private final CoreUcteNetworkImporter coreUcteNetworkImporter;
    private final FileImporter fileImporter;
    private final FileExporter fileExporter;
    private final RaoResultMerger raoResultMerger;

    public CoreCCPostProcessService(final CoreUcteNetworkImporter coreUcteNetworkImporter,
                                    final FileImporter fileImporter,
                                    final FileExporter fileExporter,
                                    final RaoResultMerger raoResultMerger) {
        this.coreUcteNetworkImporter = coreUcteNetworkImporter;
        this.fileImporter = fileImporter;
        this.fileExporter = fileExporter;
        this.raoResultMerger = raoResultMerger;
    }

    public void convertAndSaveReceivedRaoResult(final InternalCoreCCRequest coreCCRequest) {
        // At this point, coreCCRequest necessarily contains a non-null continentalHourlyRaoResult and, is SEM is enabled, a non-null semHourlyRaoResult
        // Also, at least one hourlyRaoResult has a SUCCESS status (situation with no SUCCESS status has been handled previously)

        final CoreCCPostProcessingData postProcessingData = new CoreCCPostProcessingData();
        postProcessingData.setRequest(coreCCRequest);
        try {
            initialisePostProcessingData(postProcessingData);
            initialiseRaoResultInPostProcessingData(coreCCRequest, postProcessingData);

            fileExporter.exportCneToMinio(postProcessingData);
            fileExporter.exportNetworkToMinio(postProcessingData);
            fileExporter.exportRaoResultToMinio(postProcessingData);
            fileExporter.exportMetadataToMinio(postProcessingData);
        } catch (final Exception e) {
            //no throwing exception, just save cause and pass to next timestamp
            final HourlyRaoResult continentalHourlyRaoResult = coreCCRequest.getContinentalHourlyRaoResult();
            final HourlyRaoResult semHourlyRaoResult = coreCCRequest.getSemHourlyRaoResult();
            final String errorMessage = String.format("Error occurred while post-processing RAO outputs for timestamp: %s. Cause: %s", continentalHourlyRaoResult.getRaoRequestInstant(), e);
            LOGGER.error(errorMessage, e);
            continentalHourlyRaoResult.setStatus(HourlyRaoResultStatus.FAILURE);
            if (semHourlyRaoResult != null) {
                semHourlyRaoResult.setStatus(HourlyRaoResultStatus.FAILURE);
            }
        }
    }

    private void initialisePostProcessingData(final CoreCCPostProcessingData postProcessingData) {
        final InternalCoreCCRequest coreCCRequest = postProcessingData.getRequest();

        final VirtualHubsConfiguration virtualHubsConfiguration = fileImporter.importVirtualHubs(coreCCRequest.getVirtualHub());
        postProcessingData.setVirtualHubsConfiguration(virtualHubsConfiguration);

        // Full AC network will be needed for network export
        final Network acNetwork = importNetworkFromZip(
            coreCCRequest.getCgm(), postProcessingData.getRaoRequestInstant(), virtualHubsConfiguration.getVirtualHubs()
        );
        final String initialAcNetworkVariantId = acNetwork.getVariantManager().getWorkingVariantId();
        postProcessingData.setAcNetwork(acNetwork);
        postProcessingData.setInitialAcNetworkVariantId(initialAcNetworkVariantId);

        // Full DC network will be needed to import CBCORA and GLSK in case of RAO results merging
        final Network dcNetwork = importNetworkFromZip(
            coreCCRequest.getDcCgm(), postProcessingData.getRaoRequestInstant(), virtualHubsConfiguration.getVirtualHubs()
        );
        postProcessingData.setDcNetwork(dcNetwork);

        // Area-related CRACs are needed for RAO results import and/or RAO results merging
        final HourlyRaoResult continentalHourlyRaoResult = coreCCRequest.getContinentalHourlyRaoResult();
        if (continentalHourlyRaoResult != null && TS_PREPROCESSING_FAILURE != continentalHourlyRaoResult.getErrorCode()) {
            final Network continentalNetwork = fileImporter.importNetwork(coreCCRequest.getContinentalHourlyRaoRequest().getNetworkFileUrl());
            final FbConstraintCreationContext continentalFbConstraintCreationContext = fileImporter.importCbcora(
                coreCCRequest.getCbcora().url(),
                coreCCRequest.getTimestamp(),
                continentalNetwork,
                virtualHubsConfiguration
            );
            postProcessingData.setContinentalCracCreationContext(continentalFbConstraintCreationContext);
        }

        final HourlyRaoResult semHourlyRaoResult = coreCCRequest.getSemHourlyRaoResult();
        if (coreCCRequest.isSemEnabled() && semHourlyRaoResult != null && TS_PREPROCESSING_FAILURE != semHourlyRaoResult.getErrorCode()) {
            final Network semNetwork = fileImporter.importNetwork(coreCCRequest.getSemHourlyRaoRequest().getNetworkFileUrl());
            final FbConstraintCreationContext semFbConstraintCreationContext = fileImporter.importCbcora(
                coreCCRequest.getCbcora().url(),
                coreCCRequest.getTimestamp(),
                semNetwork,
                virtualHubsConfiguration
            );
            postProcessingData.setSemCracCreationContext(semFbConstraintCreationContext);
        }

        final RaoParameters raoParameters = fileImporter.importRaoParameters(coreCCRequest.getRaoParameters().url());
        postProcessingData.setRaoParameters(raoParameters);
    }

    private Network importNetworkFromZip(final CoreCCFileResource fileResource,
                                         final String raoRequestInstant,
                                         final List<VirtualHub> virtualHubs) {
        final CgmsAndXmlHeader cgmsAndXmlHeader = fileImporter.importCgmsZip(fileResource);
        final Path cgmPath = cgmsAndXmlHeader.getNetworkPath(Instant.parse(raoRequestInstant));
        return coreUcteNetworkImporter.loadNetwork(cgmPath, virtualHubs);
    }

    private void initialiseRaoResultInPostProcessingData(final InternalCoreCCRequest coreCCRequest,
                                                         final CoreCCPostProcessingData postProcessingData) {
        final boolean semEnabled = coreCCRequest.isSemEnabled();
        final boolean continentalRaoSucceeded = coreCCRequest.getContinentalHourlyRaoResult().getStatus() == HourlyRaoResultStatus.SUCCESS;
        // SemHourlyRaoResult exists only if SEM is enabled
        final boolean semRaoSucceeded = semEnabled && coreCCRequest.getSemHourlyRaoResult().getStatus() == HourlyRaoResultStatus.SUCCESS;

        final RaoResult raoResult;
        if (semEnabled && continentalRaoSucceeded && semRaoSucceeded) {
            LOGGER.info("RAO result available for continental and SEM areas");
            // If SEM is enabled and both SEM and continental RAO succeeded, the RAO results must be merged

            // Full CBCORA is needed for the RAO results merging. Therefore, CBCORA must be imported using full DC Network.
            final FbConstraintCreationContext fbConstraintCreationContext = fileImporter.importCbcora(
                coreCCRequest.getCbcora().url(),
                coreCCRequest.getTimestamp(),
                postProcessingData.getDcNetwork(),
                postProcessingData.getVirtualHubsConfiguration()
            );
            postProcessingData.setCracCreationContext(fbConstraintCreationContext);

            raoResult = mergeRaoResults(postProcessingData);
        } else if (semEnabled && !continentalRaoSucceeded) {
            LOGGER.info("RAO result available for SEM area only");
            // If SEM is enabled and only SEM RAO succeeded (continental RAO failed),
            // the RAO result that will be used for outputs generation is the one from SEM computation

            // Only area to consider is SEM area, so full CBCORA is SEM CBCORA
            postProcessingData.setCracCreationContext(postProcessingData.getSemCracCreationContext());

            final String semRaoResultFileUrl = postProcessingData.getRequest().getSemHourlyRaoResult().getRaoResultFileUrl();
            final Crac semCrac = postProcessingData.getCrac();
            raoResult = fileImporter.importRaoResult(semRaoResultFileUrl, semCrac);
        } else {
            LOGGER.info("RAO result available for continental area only");
            // If SEM is disabled or if only continental RAO succeeded,
            // the RAO result that will be used for outputs generation is the one from continental computation

            // Only area to consider is continental area, so full CBCORA is continental CBCORA
            postProcessingData.setCracCreationContext(postProcessingData.getContinentalCracCreationContext());

            final String continentalRaoResultFileUrl = postProcessingData.getRequest().getContinentalHourlyRaoResult().getRaoResultFileUrl();
            final Crac continentalCrac = postProcessingData.getCrac();
            raoResult = fileImporter.importRaoResult(continentalRaoResultFileUrl, continentalCrac);
        }
        postProcessingData.setRaoResult(raoResult);
    }

    private RaoResult mergeRaoResults(final CoreCCPostProcessingData postProcessingData) {
        final InternalCoreCCRequest coreCCRequest = postProcessingData.getRequest();
        final HourlyRaoResult continentalHourlyRaoResult = coreCCRequest.getContinentalHourlyRaoResult();
        final HourlyRaoResult semHourlyRaoResult = coreCCRequest.getSemHourlyRaoResult();

        final RaoResult continentalRaoResult = fileImporter.importRaoResult(continentalHourlyRaoResult.getRaoResultFileUrl(), postProcessingData.getContinentalCrac());
        final RaoResult semRaoResult = fileImporter.importRaoResult(semHourlyRaoResult.getRaoResultFileUrl(), postProcessingData.getSemCrac());

        // ReferenceProgram and GLSK are required for RaoResult merging but we don't need them for any other action
        // So we only import those files here without adding them to the postProcessingData
        final ReferenceProgram referenceProgram = fileImporter.importReferenceProgram(coreCCRequest.getRefProg(), coreCCRequest.getTimestamp());
        final ZonalData<SensitivityVariableSet> glskProvider = fileImporter.importGlsk(coreCCRequest.getGlsk().url(), coreCCRequest.getTimestamp(), postProcessingData.getDcNetwork());

        return raoResultMerger.mergeRaoResults(continentalRaoResult,
                                               semRaoResult,
                                               postProcessingData.getAcNetwork(),
                                               postProcessingData.getCrac(), // At this point, this is the full CRAC
                                               referenceProgram,
                                               glskProvider,
                                               postProcessingData.getRaoParameters(),
                                               ReportNode.NO_OP,
                                               postProcessingData.getInitialAcNetworkVariantId());
    }
}

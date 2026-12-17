use crate::{
    instruction::{self, InstructionTool},
    sync::{self, Asset, Reporter, Result, State},
};
use std::path::Path;

pub struct Handler(pub Vec<InstructionTool>);

impl sync::Handler for Handler {
    fn kind(&self) -> &'static str {
        "INSTRUCTION"
    }
    fn prepare(&self, assets: &[Asset]) -> Result<Box<dyn sync::Prepared + '_>> {
        let assets = assets
            .iter()
            .filter(|a| a.kind == self.kind())
            .cloned()
            .collect();
        Ok(Box::new(InstructionPlan {
            assets,
            tools: &self.0,
        }))
    }
}

struct InstructionPlan<'a> {
    assets: Vec<Asset>,
    tools: &'a [InstructionTool],
}
impl sync::Prepared for InstructionPlan<'_> {
    fn apply(
        self: Box<Self>,
        state_path: &Path,
        state: &mut State,
        force: bool,
        reporter: &mut dyn Reporter,
    ) -> Result<()> {
        instruction::apply(
            &self.assets,
            self.tools,
            state_path,
            state,
            force,
            &mut sync::ReporterRef(reporter),
        );
        Ok(())
    }
}

"""mac-form mutants: each must compile and make mac-form/main.swift fail. usage: mutants.py ROOT"""
import os, sys
sys.path.insert(0, os.path.dirname(os.path.dirname(os.path.abspath(__file__))))
import module
FORM = "Sources/SillHost/MacForm.swift"
M = [
    ('a battery ignored', FORM, '        if hasInternalBattery { return laptop }\n',
     ''),
    ('Macmini is a desktop', FORM, 'if model.hasPrefix("Macmini") { return mini }',
     ''),
    ('the table unread', FORM, 'return models[model] ?? desktop',
     'return desktop'),
    ('an unknown Mac is a mini', FORM, 'return models[model] ?? desktop',
     'return models[model] ?? mini'),
]
sys.exit(0 if module.mutate("mac-form", M, sys.argv[1]) else 1)

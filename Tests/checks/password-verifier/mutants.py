"""password-verifier mutants: each must compile and make password-verifier/main.swift fail. usage: mutants.py ROOT"""
import os, sys
sys.path.insert(0, os.path.dirname(os.path.dirname(os.path.abspath(__file__))))
import module
VER = "Sources/SillHost/PasswordVerifierValue.swift"
M = [
    ('any signature stands', VER, 'return verify(message(key: key, setAt: setAt, macID: macID), signature) ? .set(key: key, setAt: setAt) : .none',
     'return .set(key: key, setAt: setAt)'),
    ("another Mac's record stands", VER, 'guard parts[3] == macID else { return .newKey }',
     ''),
    ('the date unsigned', VER, 'Data("sill-password-verifier-v1\\n\\(macID)\\n\\(Base64URL.encode(key))\\n\\(setAt)".utf8)',
     'Data("sill-password-verifier-v1\\n\\(macID)\\n\\(Base64URL.encode(key))".utf8)'),
    ('a short key written', VER, 'guard key.count == 32, let signature',
     'guard let signature'),
    ('an empty signature written', VER, 'let signature = sign(message(key: key, setAt: setAt, macID: macID)), !signature.isEmpty else { return nil }',
     'let signature = sign(message(key: key, setAt: setAt, macID: macID)) else { return nil }'),
    ('a record with more parts read', VER, 'guard parts.count == 5,',
     'guard parts.count >= 5,'),
]
sys.exit(0 if module.mutate("password-verifier", M, sys.argv[1]) else 1)
